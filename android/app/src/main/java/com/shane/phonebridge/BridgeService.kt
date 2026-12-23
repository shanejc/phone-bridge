package com.shane.phonebridge

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.net.NetworkInterface
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

class BridgeService : Service() {

    companion object {
        var isRunning = false
            private set

        private val _notifications = mutableListOf<PhoneNotification>()
        private val _smsMessages = mutableListOf<SmsMessage>()
        private val _calls = mutableListOf<CallEvent>()
        private val clients = ConcurrentHashMap.newKeySet<DefaultWebSocketServerSession>()

        fun addNotification(n: PhoneNotification) {
            synchronized(_notifications) {
                _notifications.add(0, n)
                if (_notifications.size > 500) _notifications.removeLast()
            }
            broadcast(Json.encodeToString(n))
        }

        fun addSms(m: SmsMessage) {
            synchronized(_smsMessages) {
                _smsMessages.add(0, m)
                if (_smsMessages.size > 500) _smsMessages.removeLast()
            }
            broadcast(Json.encodeToString(m))
        }

        fun addCall(c: CallEvent) {
            synchronized(_calls) {
                _calls.add(0, c)
                if (_calls.size > 200) _calls.removeLast()
            }
            broadcast(Json.encodeToString(c))
        }

        fun getNotifications(limit: Int = 50, app: String? = null): List<PhoneNotification> {
            return synchronized(_notifications) {
                _notifications.filter { app == null || it.packageName == app }.take(limit)
            }
        }

        fun getSms(limit: Int = 50, number: String? = null): List<SmsMessage> {
            return synchronized(_smsMessages) {
                _smsMessages.filter { number == null || it.number == number }.take(limit)
            }
        }

        fun getCalls(limit: Int = 50): List<CallEvent> {
            return synchronized(_calls) {
                _calls.take(limit)
            }
        }

        private fun broadcast(json: String) {
            val dead = mutableListOf<DefaultWebSocketServerSession>()
            clients.forEach { session ->
                try {
                    session.launch {
                        session.outgoing.send(Frame.Text(json))
                    }
                } catch (e: Exception) {
                    dead.add(session)
                }
            }
            clients.removeAll(dead.toSet())
        }

        fun getLocalIp(): String {
            return try {
                val interfaces = NetworkInterface.getNetworkInterfaces().toList()
                // Prefer WiFi interfaces, skip cellular
                val wifiNames = setOf("wlan0", "wlan1", "eth0", "eth1", "ap0")
                val cellularNames = setOf("rmnet", "ccmni", "v4-rmnet", "clat", "p2p")

                // First pass: prefer known WiFi interface names
                for (intf in interfaces) {
                    if (!intf.isUp || intf.isLoopback) continue
                    if (wifiNames.any { intf.name.startsWith(it) }) {
                        for (addr in intf.inetAddresses) {
                            val host = addr.hostAddress
                            if (host != null && !host.contains(":")) {
                                return host
                            }
                        }
                    }
                }

                // Second pass: any non-cellular, non-loopback IPv4
                for (intf in interfaces) {
                    if (!intf.isUp || intf.isLoopback) continue
                    if (cellularNames.any { intf.name.startsWith(it) }) continue
                    for (addr in intf.inetAddresses) {
                        val host = addr.hostAddress
                        if (host != null && !host.contains(":")) {
                            return host
                        }
                    }
                }
                "0.0.0.0"
            } catch (_: Exception) { "0.0.0.0" }
        }

        private var appContext: Context? = null
    }

    override fun onCreate() {
        super.onCreate()
        appContext = applicationContext
        isRunning = true
        startForeground()
        startServer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
    }

    private fun startForeground() {
        val channelId = "phone_bridge_channel"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Phone Bridge", NotificationManager.IMPORTANCE_LOW)
            nm.createNotificationChannel(channel)
        }
        val intent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Phone Bridge")
            .setContentText("Running on http://${getLocalIp()}:8745")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        startForeground(1, notification)
    }

    private fun startServer() {
        embeddedServer(Netty, port = 8745) {
            install(ContentNegotiation) { json() }
            install(WebSockets) {
                pingPeriod = 15.seconds
                timeout = 30.seconds
            }
            routing {
                get("/") {
                    call.respond(mapOf("status" to "ok", "version" to "0.1.0"))
                }
                route("/api/v1") {
                    get("/notifications") {
                        val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 50
                        val app = call.request.queryParameters["app"]
                        call.respond(getNotifications(limit, app))
                    }
                    post("/notifications/dismiss") {
                        val req = call.receive<Map<String, String>>()
                        val notifId = req["id"]
                        if (notifId == null) {
                            call.respond(HttpStatusCode.BadRequest, mapOf("success" to false, "error" to "Missing id"))
                        } else {
                            val ok = NotificationService.dismissNotification(notifId)
                            call.respond(mapOf("success" to ok))
                        }
                    }
                    post("/notifications/reply") {
                        val req = call.receive<Map<String, String>>()
                        val notifId = req["id"]
                        val message = req["message"]
                        if (notifId == null || message == null) {
                            call.respond(HttpStatusCode.BadRequest, mapOf("success" to false, "error" to "Missing id or message"))
                        } else {
                            val ok = NotificationService.replyToNotification(notifId, message)
                            call.respond(mapOf("success" to ok))
                        }
                    }
                    get("/sms") {
                        val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 50
                        val number = call.request.queryParameters["number"]
                        call.respond(getSms(limit, number))
                    }
                    get("/calls") {
                        val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 50
                        call.respond(getCalls(limit))
                    }
                    post("/sms/send") {
                        val req = call.receive<SmsSendRequest>()
                        val result = SmsUtils.sendSms(applicationContext, req.number, req.body)
                        call.respond(
                            mapOf(
                                "success" to result.success,
                                "method" to result.method,
                                "message" to result.message
                            )
                        )
                    }
                    get("/clipboard") {
                        val text = ClipboardUtils.getText(applicationContext)
                        call.respond(mapOf("text" to text))
                    }
                    post("/clipboard") {
                        val req = call.receive<Map<String, String>>()
                        val text = req["text"]
                        if (text == null) {
                            call.respond(HttpStatusCode.BadRequest, mapOf("success" to false, "error" to "Missing text"))
                        } else {
                            val ok = ClipboardUtils.setText(applicationContext, text)
                            call.respond(mapOf("success" to ok))
                        }
                    }
                    get("/location") {
                        val loc = LocationUtils.getLastLocation(applicationContext)
                        if (loc != null) {
                            call.respond(loc)
                        } else {
                            call.respond(HttpStatusCode.NotFound, mapOf("error" to "No location available"))
                        }
                    }
                    get("/device") {
                        val battery = BatteryUtils.getLevel(applicationContext)
                        call.respond(
                            mapOf(
                                "battery" to battery,
                                "ip" to getLocalIp(),
                                "running" to isRunning
                            )
                        )
                    }
                }
                webSocket("/ws") {
                    clients.add(this)
                    try {
                        incoming.consumeEach { frame ->
                            if (frame is Frame.Text) {
                                val text = frame.readText()
                                outgoing.send(Frame.Text("ack: $text"))
                            }
                        }
                    } finally {
                        clients.remove(this)
                    }
                }
            }
        }.start(wait = false)
    }
}
