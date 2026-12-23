"""MCP server exposing Phone Bridge capabilities."""

import asyncio
import os
from typing import Any

from mcp.server.models import InitializationOptions
from mcp.server import NotificationOptions, Server
from mcp.server.stdio import stdio_server
from mcp.types import (
    Resource,
    Tool,
    TextContent,
    ImageContent,
    EmbeddedResource,
    LoggingLevel,
)
import mcp.types as types

import sys
sys.path.insert(0, os.path.join(os.path.dirname(__file__), "../../bridge/src"))
from client import PhoneBridgeClient

PHONE_URL = os.environ.get("PHONE_BRIDGE_URL", "http://phone.local:8745")

server = Server("phone-bridge")
client = PhoneBridgeClient(PHONE_URL)


@server.list_resources()
async def handle_list_resources() -> list[Resource]:
    return [
        Resource(
            uri="phone://notifications/latest",
            name="Latest Phone Notifications",
            mimeType="application/json",
            description="Most recent notifications from the Android phone",
        ),
        Resource(
            uri="phone://sms/latest",
            name="Latest SMS Messages",
            mimeType="application/json",
            description="Most recent SMS messages",
        ),
        Resource(
            uri="phone://device/info",
            name="Device Info",
            mimeType="application/json",
            description="Battery, IP, and bridge status",
        ),
    ]


@server.read_resource()
async def handle_read_resource(uri: Any) -> str:
    if str(uri) == "phone://notifications/latest":
        notifs = await client.get_notifications(limit=20)
        import json
        return json.dumps([n.__dict__ for n in notifs], indent=2, default=str)
    elif str(uri) == "phone://sms/latest":
        msgs = await client.get_sms(limit=20)
        import json
        return json.dumps([m.__dict__ for m in msgs], indent=2, default=str)
    elif str(uri) == "phone://device/info":
        info = await client.get_device_info()
        import json
        return json.dumps(info.__dict__, indent=2, default=str)
    raise ValueError(f"Unknown resource: {uri}")


@server.list_tools()
async def handle_list_tools() -> list[Tool]:
    return [
        Tool(
            name="get_notifications",
            description="Get recent notifications from the phone",
            inputSchema={
                "type": "object",
                "properties": {
                    "limit": {"type": "integer", "default": 20, "description": "Max notifications to return"},
                    "app": {"type": "string", "description": "Filter by app package name"},
                },
            },
        ),
        Tool(
            name="get_sms",
            description="Get recent SMS messages",
            inputSchema={
                "type": "object",
                "properties": {
                    "limit": {"type": "integer", "default": 20},
                    "number": {"type": "string", "description": "Filter by phone number"},
                },
            },
        ),
        Tool(
            name="send_sms",
            description="Send an SMS message from the phone",
            inputSchema={
                "type": "object",
                "properties": {
                    "number": {"type": "string", "description": "Recipient phone number"},
                    "body": {"type": "string", "description": "Message body"},
                },
                "required": ["number", "body"],
            },
        ),
        Tool(
            name="dismiss_notification",
            description="Dismiss/clear a notification from the phone",
            inputSchema={
                "type": "object",
                "properties": {
                    "id": {"type": "string", "description": "Notification ID to dismiss"},
                },
                "required": ["id"],
            },
        ),
        Tool(
            name="reply_to_notification",
            description="Reply to a notification that supports inline replies (e.g., Messages, WhatsApp, Slack)",
            inputSchema={
                "type": "object",
                "properties": {
                    "id": {"type": "string", "description": "Notification ID to reply to"},
                    "message": {"type": "string", "description": "Reply message text"},
                },
                "required": ["id", "message"],
            },
        ),
        Tool(
            name="get_clipboard",
            description="Read the current text from the phone clipboard",
            inputSchema={"type": "object", "properties": {}},
        ),
        Tool(
            name="set_clipboard",
            description="Write text to the phone clipboard",
            inputSchema={
                "type": "object",
                "properties": {
                    "text": {"type": "string", "description": "Text to put on clipboard"},
                },
                "required": ["text"],
            },
        ),
        Tool(
            name="get_location",
            description="Get the phone's last known GPS/coarse location",
            inputSchema={"type": "object", "properties": {}},
        ),
        Tool(
            name="get_device_info",
            description="Get phone battery, IP, and bridge status",
            inputSchema={"type": "object", "properties": {}},
        ),
    ]


@server.call_tool()
async def handle_call_tool(name: str, arguments: dict | None) -> list[types.TextContent]:
    arguments = arguments or {}
    try:
        if name == "get_notifications":
            notifs = await client.get_notifications(
                limit=arguments.get("limit", 20),
                app=arguments.get("app"),
            )
            lines = []
            for n in notifs:
                lines.append(
                    f"[{n.post_time_iso}] {n.app_name}: {n.title or '(no title)'}\n  {n.text or '(no text)'}"
                )
            return [TextContent(type="text", text="\n\n".join(lines) if lines else "No notifications")]

        elif name == "get_sms":
            msgs = await client.get_sms(
                limit=arguments.get("limit", 20),
                number=arguments.get("number"),
            )
            lines = []
            for m in msgs:
                dir_label = "→" if m.type == "sent" else "←"
                lines.append(f"[{m.time_iso}] {dir_label} {m.number}\n  {m.body}")
            return [TextContent(type="text", text="\n\n".join(lines) if lines else "No SMS messages")]

        elif name == "send_sms":
            result = await client.send_sms(arguments["number"], arguments["body"])
            method = result.get("method", "unknown")
            message = result.get("message", "")
            if result.get("success"):
                if method == "intent":
                    text = f"Opened SMS app — tap send to confirm.\n{message}"
                else:
                    text = f"Sent ✅ ({method})\n{message}"
            else:
                text = f"Failed ❌\n{message}"
            return [TextContent(type="text", text=text)]

        elif name == "dismiss_notification":
            result = await client.dismiss_notification(arguments["id"])
            if result.get("success"):
                return [TextContent(type="text", text="Dismissed ✅")]
            else:
                return [TextContent(type="text", text="Failed to dismiss ❌")]

        elif name == "reply_to_notification":
            result = await client.reply_to_notification(arguments["id"], arguments["message"])
            if result.get("success"):
                return [TextContent(type="text", text="Reply sent ✅")]
            else:
                return [TextContent(type="text", text="Failed to reply ❌ — notification may not support replies or was dismissed")]

        elif name == "get_clipboard":
            text = await client.get_clipboard()
            if text is not None:
                return [TextContent(type="text", text=f"Clipboard: {text}")]
            else:
                return [TextContent(type="text", text="Clipboard is empty or unavailable")]

        elif name == "set_clipboard":
            ok = await client.set_clipboard(arguments["text"])
            return [TextContent(type="text", text="Clipboard set ✅" if ok else "Failed to set clipboard ❌")]

        elif name == "get_location":
            loc = await client.get_location()
            if loc is not None:
                lat = loc.get("latitude")
                lon = loc.get("longitude")
                acc = loc.get("accuracy")
                provider = loc.get("provider", "unknown")
                text = f"Location ({provider}): {lat}, {lon}"
                if acc:
                    text += f"\nAccuracy: ±{acc}m"
                return [TextContent(type="text", text=text)]
            else:
                return [TextContent(type="text", text="No location available. Ensure location services are enabled and the app has location permission.")]

        elif name == "get_device_info":
            info = await client.get_device_info()
            text = f"Battery: {info.battery}%\nIP: {info.ip}\nBridge running: {info.running}"
            return [TextContent(type="text", text=text)]

        else:
            return [TextContent(type="text", text=f"Unknown tool: {name}")]
    except Exception as e:
        return [TextContent(type="text", text=f"Error: {e}")]


async def main():
    async with stdio_server(server) as (read_stream, write_stream):
        await server.run(
            read_stream,
            write_stream,
            InitializationOptions(
                server_name="phone-bridge",
                server_version="0.1.0",
                capabilities=server.get_capabilities(
                    notification_options=NotificationOptions(),
                    experimental_capabilities={},
                ),
            ),
        )


if __name__ == "__main__":
    asyncio.run(main())
