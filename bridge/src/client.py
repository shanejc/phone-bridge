"""Client for talking to the Android Phone Bridge HTTP API."""

import asyncio
import json
from dataclasses import dataclass
from datetime import datetime
from typing import Optional

import aiohttp


@dataclass
class PhoneNotification:
    id: str
    package_name: str
    app_name: str
    title: Optional[str]
    text: Optional[str]
    ticker_text: Optional[str]
    post_time: int
    is_ongoing: bool
    is_clearable: bool

    @property
    def post_time_iso(self) -> str:
        return datetime.fromtimestamp(self.post_time / 1000).isoformat()


@dataclass
class SmsMessage:
    id: str
    number: str
    body: str
    timestamp: int
    type: str = "received"

    @property
    def time_iso(self) -> str:
        return datetime.fromtimestamp(self.timestamp / 1000).isoformat()


@dataclass
class DeviceInfo:
    battery: int
    ip: str
    running: bool


class PhoneBridgeClient:
    def __init__(self, base_url: str = "http://phone.local:8745"):
        self.base_url = base_url.rstrip("/")
        self._session: Optional[aiohttp.ClientSession] = None

    async def _session(self) -> aiohttp.ClientSession:
        if self._session is None or self._session.closed:
            self._session = aiohttp.ClientSession()
        return self._session

    async def close(self):
        if self._session and not self._session.closed:
            await self._session.close()

    async def health(self) -> dict:
        async with aiohttp.ClientSession() as s:
            async with s.get(f"{self.base_url}/") as r:
                return await r.json()

    async def get_notifications(
        self, limit: int = 50, app: Optional[str] = None
    ) -> list[PhoneNotification]:
        params = {"limit": limit}
        if app:
            params["app"] = app
        async with aiohttp.ClientSession() as s:
            async with s.get(f"{self.base_url}/api/v1/notifications", params=params) as r:
                data = await r.json()
                return [PhoneNotification(**n) for n in data]

    async def get_sms(
        self, limit: int = 50, number: Optional[str] = None
    ) -> list[SmsMessage]:
        params = {"limit": limit}
        if number:
            params["number"] = number
        async with aiohttp.ClientSession() as s:
            async with s.get(f"{self.base_url}/api/v1/sms", params=params) as r:
                data = await r.json()
                return [SmsMessage(**m) for m in data]

    async def send_sms(self, number: str, body: str) -> dict:
        payload = {"number": number, "body": body}
        async with aiohttp.ClientSession() as s:
            async with s.post(
                f"{self.base_url}/api/v1/sms/send", json=payload
            ) as r:
                return await r.json()

    async def get_device_info(self) -> DeviceInfo:
        async with aiohttp.ClientSession() as s:
            async with s.get(f"{self.base_url}/api/v1/device") as r:
                data = await r.json()
                return DeviceInfo(**data)

    async def dismiss_notification(self, notif_id: str) -> dict:
        payload = {"id": notif_id}
        async with aiohttp.ClientSession() as s:
            async with s.post(
                f"{self.base_url}/api/v1/notifications/dismiss", json=payload
            ) as r:
                return await r.json()

    async def reply_to_notification(self, notif_id: str, message: str) -> dict:
        payload = {"id": notif_id, "message": message}
        async with aiohttp.ClientSession() as s:
            async with s.post(
                f"{self.base_url}/api/v1/notifications/reply", json=payload
            ) as r:
                return await r.json()

    async def get_clipboard(self) -> Optional[str]:
        async with aiohttp.ClientSession() as s:
            async with s.get(f"{self.base_url}/api/v1/clipboard") as r:
                data = await r.json()
                return data.get("text")

    async def set_clipboard(self, text: str) -> bool:
        payload = {"text": text}
        async with aiohttp.ClientSession() as s:
            async with s.post(f"{self.base_url}/api/v1/clipboard", json=payload) as r:
                data = await r.json()
                return data.get("success", False)

    async def get_location(self) -> Optional[dict]:
        async with aiohttp.ClientSession() as s:
            async with s.get(f"{self.base_url}/api/v1/location") as r:
                if r.status == 404:
                    return None
                return await r.json()

    async def stream_notifications(self, callback):
        """WebSocket stream of real-time events from phone."""
        async with aiohttp.ClientSession() as s:
            async with s.ws_connect(f"{self.base_url}/ws") as ws:
                async for msg in ws:
                    if msg.type == aiohttp.WSMsgType.TEXT:
                        try:
                            data = json.loads(msg.data)
                            await callback(data)
                        except json.JSONDecodeError:
                            pass
                    elif msg.type in (aiohttp.WSMsgType.CLOSED, aiohttp.WSMsgType.ERROR):
                        break
