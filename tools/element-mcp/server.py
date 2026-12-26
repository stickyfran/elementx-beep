"""Element / Matrix (Tuwunel) MCP Server with full Beeper bridge support.

Exposes tools to list/search rooms, read chronological messages (including merged
sibling rooms), search messages across chats, inspect unread summaries, send
messages/reactions/media, mark rooms read, download media, manage merged
contacts, contact dossiers, Beeper labels, and transcribe audio via Gemini Web.
"""

from __future__ import annotations

import asyncio
import datetime as dt
import mimetypes
import os
import re
import time
import urllib.parse
import uuid
from pathlib import Path
from typing import Any

import httpx
from dotenv import load_dotenv
try:
    from mcp.server.mcpserver import MCPServer
except ImportError:
    from mcp.server.fastmcp import FastMCP as MCPServer  # type: ignore[no-redef]

# Load .env from the directory containing this script
_SCRIPT_DIR = Path(__file__).resolve().parent
load_dotenv(_SCRIPT_DIR / ".env")

HOMESERVER = os.getenv("MATRIX_HOMESERVER", "https://francomusco.duckdns.org").rstrip("/")
USER_ID = os.getenv("MATRIX_USER_ID", "@franco:francomusco.duckdns.org")
ACCESS_TOKEN = os.getenv("MATRIX_ACCESS_TOKEN", "")
DEFAULT_MEDIA_DIR = Path("/tmp/element-mcp-media")

MERGE_KEYS = (
    "com.beeper.merged_chats",
    "com.beeper.merged_contacts",
    "m.fluffybeep.merges",
)
DOSSIERS_KEY = "com.beeper.contact_dossiers"
LABELS_KEY = "com.beeper.labels"
HANDLES_KEY = "com.beeper.room_handles"

NETWORK_PREFIXES: tuple[tuple[str, str], ...] = (
    ("@whatsapp_", "whatsapp"),
    ("@instagram_", "instagram"),
    ("@meta_", "instagram"),
    ("@telegram_", "telegram"),
    ("@signal_", "signal"),
    ("@discord_", "discord"),
    ("@facebook_", "facebook"),
    ("@slack_", "slack"),
    ("@googlechat_", "googlechat"),
)

BOT_LOCALPART_RE = re.compile(
    r"^@(whatsappbot|instagrambot|metabot|telegrambot|signalbot|discordbot|facebookbot|slackbot|googlechatbot):",
    re.IGNORECASE,
)

mcp = MCPServer("element-matrix")


def _detect_network_from_mxid(mxid: str) -> str | None:
    lower = mxid.lower()
    if BOT_LOCALPART_RE.match(lower):
        return None
    for prefix, net in NETWORK_PREFIXES:
        if lower.startswith(prefix):
            return net
    return None


def _is_bridge_bot(mxid: str) -> bool:
    return bool(BOT_LOCALPART_RE.match(mxid.lower()))


def _ts_to_iso(ts_ms: int | None) -> str:
    if not ts_ms:
        return ""
    return dt.datetime.fromtimestamp(ts_ms / 1000.0, tz=dt.timezone.utc).astimezone().isoformat(timespec="seconds")


def _iso_to_ts(iso_str: str) -> int:
    if not iso_str:
        return 0
    s = iso_str.strip()
    if s.endswith("Z"):
        s = s[:-1] + "+00:00"
    parsed = dt.datetime.fromisoformat(s)
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=dt.timezone.utc)
    return int(parsed.timestamp() * 1000)


def _quote(segment: str) -> str:
    return urllib.parse.quote(segment, safe="")


def _parse_merged_contacts(data: Any) -> dict[str, dict[str, Any]]:
    result: dict[str, dict[str, Any]] = {}
    if not data:
        return result
    if isinstance(data, list):
        for i, obj in enumerate(data):
            if isinstance(obj, dict):
                mid = str(obj.get("id") or obj.get("merge_id") or obj.get("mergeId") or f"mc_{i}")
                result[mid] = _normalize_merge(mid, obj)
        return result
    if not isinstance(data, dict):
        return result

    container = data.get("contacts") or data.get("merged_chats") or data.get("chats")
    if isinstance(container, dict):
        for mid, obj in container.items():
            if isinstance(obj, dict) and not mid.startswith("_"):
                result[mid] = _normalize_merge(mid, obj)
    elif isinstance(data.get("merges"), list):
        for i, obj in enumerate(data["merges"]):
            if isinstance(obj, dict):
                mid = str(obj.get("id") or obj.get("merge_id") or obj.get("mergeId") or f"mc_{i}")
                result[mid] = _normalize_merge(mid, obj)
    else:
        for mid, obj in data.items():
            if mid in ("contacts", "merges", "merged_chats", "chats") or mid.startswith("_"):
                continue
            if isinstance(obj, dict):
                result[mid] = _normalize_merge(mid, obj)
    return {k: v for k, v in result.items() if v["roomIds"] or v["displayName"]}


def _normalize_merge(merge_id: str, obj: dict[str, Any]) -> dict[str, Any]:
    display_name = str(
        obj.get("displayName")
        or obj.get("display_name")
        or obj.get("name")
        or obj.get("title")
        or ""
    ).strip()
    raw_rooms = (
        obj.get("roomIds")
        or obj.get("room_ids")
        or obj.get("rooms")
        or obj.get("chats")
        or obj.get("chat_ids")
        or []
    )
    room_ids = [str(r) for r in raw_rooms if isinstance(r, str) and r.strip()]
    out: dict[str, Any] = {
        "id": merge_id,
        "displayName": display_name,
        "roomIds": list(dict.fromkeys(room_ids)),
        "createdAt": int(obj.get("createdAt") or obj.get("created_at") or int(time.time())),
    }
    for k_camel, k_snake in (
        ("avatarMxc", "avatar_mxc"),
        ("phoneContactId", "phone_contact_id"),
        ("customWhatsAppPhone", "custom_whatsapp_phone"),
        ("customInstagramHandle", "custom_instagram_handle"),
    ):
        val = obj.get(k_camel) or obj.get(k_snake)
        if val:
            out[k_camel] = val
    return out


def _serialize_merged_contacts(contacts: dict[str, dict[str, Any]]) -> dict[str, Any]:
    serialized: dict[str, Any] = {}
    for mid, c in contacts.items():
        obj: dict[str, Any] = {
            "displayName": c.get("displayName", ""),
            "roomIds": list(c.get("roomIds", [])),
            "createdAt": int(c.get("createdAt") or int(time.time())),
        }
        for k in ("avatarMxc", "phoneContactId", "customWhatsAppPhone", "customInstagramHandle"):
            if c.get(k):
                obj[k] = c[k]
        serialized[mid] = obj
    return {"contacts": serialized}


def _parse_dossiers(data: Any) -> dict[str, dict[str, Any]]:
    if not isinstance(data, dict):
        return {}
    container = data.get("dossiers") if isinstance(data.get("dossiers"), dict) else data
    out: dict[str, dict[str, Any]] = {}
    for key, obj in container.items():
        if key == "dossiers" or key.startswith("_") or not isinstance(obj, dict):
            continue
        events = obj.get("keyEvents") or obj.get("key_events") or obj.get("events") or []
        out[key] = {
            "id": key,
            "education": obj.get("education") or None,
            "occupation": obj.get("occupation") or obj.get("work") or None,
            "location": obj.get("location") or obj.get("city") or None,
            "birthday": obj.get("birthday") or None,
            "keyEvents": [str(e) for e in events if str(e).strip()],
            "notes": obj.get("notes") or None,
            "lastUpdated": int(obj.get("lastUpdated") or obj.get("last_updated") or int(time.time())),
        }
    return out


def _serialize_dossiers(dossiers: dict[str, dict[str, Any]]) -> dict[str, Any]:
    out: dict[str, Any] = {}
    for did, d in dossiers.items():
        obj: dict[str, Any] = {
            "keyEvents": list(d.get("keyEvents", [])),
            "lastUpdated": int(d.get("lastUpdated") or int(time.time())),
        }
        for k in ("education", "occupation", "location", "birthday", "notes"):
            if d.get(k):
                obj[k] = d[k]
        out[did] = obj
    return {"dossiers": out}


def _format_event(ev: dict[str, Any], member_names: dict[str, str], room_id: str, room_name: str, network: str | None) -> dict[str, Any]:
    content = ev.get("content") or {}
    ev_type = ev.get("type", "")
    sender = ev.get("sender", "")
    sender_name = member_names.get(sender) or sender
    ts = ev.get("origin_server_ts")
    relates = content.get("m.relates_to") or {}
    reply_to = (relates.get("m.in_reply_to") or {}).get("event_id")

    item: dict[str, Any] = {
        "event_id": ev.get("event_id", ""),
        "room_id": room_id,
        "room_name": room_name,
        "network": network,
        "sender": sender,
        "sender_name": sender_name,
        "timestamp_ms": ts,
        "timestamp": _ts_to_iso(ts),
        "type": ev_type,
    }
    if ev_type == "m.room.message":
        item["msgtype"] = content.get("msgtype", "")
        item["body"] = content.get("body", "")
        if content.get("url"):
            item["media_mxc"] = content["url"]
        info = content.get("info")
        if isinstance(info, dict):
            if info.get("mimetype"):
                item["mimetype"] = info["mimetype"]
            if info.get("duration"):
                item["duration_ms"] = info["duration"]
        if reply_to:
            item["reply_to_event_id"] = reply_to
        if relates.get("rel_type") == "m.replace":
            item["edited_event_id"] = relates.get("event_id")
    elif ev_type == "m.room.encrypted":
        item["body"] = "[encrypted event]"
    elif ev_type == "m.sticker":
        item["msgtype"] = "m.sticker"
        item["body"] = content.get("body", "[sticker]")
        if content.get("url"):
            item["media_mxc"] = content["url"]
    else:
        item["body"] = content.get("body") or f"[{ev_type}]"
    return item


class MatrixClient:
    def __init__(self, homeserver: str, user_id: str, access_token: str) -> None:
        if not access_token:
            raise RuntimeError("MATRIX_ACCESS_TOKEN is not set. Configure tools/element-mcp/.env.")
        self.homeserver = homeserver.rstrip("/")
        self.user_id = user_id
        self.access_token = access_token
        self._client: httpx.AsyncClient | None = None
        self._cache_ts: float = 0.0
        self._cache_ttl: float = 60.0
        self._cache_lock = asyncio.Lock()
        self._rooms_cache: dict[str, dict[str, Any]] = {}
        self._account_data_cache: dict[str, Any] = {}
        self._direct_room_ids: set[str] = set()

    def _http(self) -> httpx.AsyncClient:
        if self._client is None or self._client.is_closed:
            self._client = httpx.AsyncClient(
                base_url=self.homeserver,
                headers={"Authorization": f"Bearer {self.access_token}"},
                timeout=httpx.Timeout(60.0, connect=15.0),
            )
        return self._client

    async def request(
        self,
        method: str,
        path: str,
        *,
        params: dict[str, Any] | None = None,
        json_body: Any = None,
        content: bytes | None = None,
        headers: dict[str, str] | None = None,
        allow_404: bool = False,
    ) -> Any:
        resp = await self._http().request(
            method,
            path,
            params=params,
            json=json_body,
            content=content,
            headers=headers,
        )
        if allow_404 and resp.status_code == 404:
            return None
        resp.raise_for_status()
        if not resp.content:
            return {}
        ct = resp.headers.get("content-type", "")
        if "application/json" in ct or resp.text.startswith(("{", "[")):
            return resp.json()
        return resp.content

    async def get_account_data(self, key: str) -> Any:
        return await self.request(
            "GET",
            f"/_matrix/client/v3/user/{_quote(self.user_id)}/account_data/{_quote(key)}",
            allow_404=True,
        )

    async def set_account_data(self, key: str, value: Any) -> None:
        await self.request(
            "PUT",
            f"/_matrix/client/v3/user/{_quote(self.user_id)}/account_data/{_quote(key)}",
            json_body=value,
        )
        self._account_data_cache[key] = value

    async def get_room_account_data(self, room_id: str, key: str) -> Any:
        return await self.request(
            "GET",
            f"/_matrix/client/v3/user/{_quote(self.user_id)}/rooms/{_quote(room_id)}/account_data/{_quote(key)}",
            allow_404=True,
        )

    async def ensure_cache(self, force: bool = False) -> None:
        async with self._cache_lock:
            now = time.monotonic()
            if not force and self._rooms_cache and (now - self._cache_ts) < self._cache_ttl:
                return

            sync_body = {
                "lists": {
                    "all": {
                        "ranges": [[0, 1500]],
                        "required_state": [
                            ["m.room.name", ""],
                            ["m.room.topic", ""],
                            ["m.room.avatar", ""],
                            ["m.room.create", ""],
                            ["m.room.canonical_alias", ""],
                            ["m.room.member", "$LAZY"],
                        ],
                        "timeline_limit": 1,
                    }
                },
                "extensions": {
                    "account_data": {"enabled": True},
                },
            }

            sync_data = await self.request(
                "POST",
                "/_matrix/client/unstable/org.matrix.simplified_msc3575/sync",
                params={"timeout": 0},
                json_body=sync_body,
            )

            ext_ad = (sync_data.get("extensions") or {}).get("account_data") or {}
            account_data: dict[str, Any] = {}
            for ev in ext_ad.get("global") or []:
                ev_type = ev.get("type")
                if ev_type:
                    account_data[ev_type] = ev.get("content")
            self._account_data_cache = account_data

            per_room_ad: dict[str, list[dict[str, Any]]] = ext_ad.get("rooms") or {}

            direct_ids: set[str] = set()
            m_direct = account_data.get("m.direct")
            if isinstance(m_direct, dict):
                for rids in m_direct.values():
                    if isinstance(rids, list):
                        for rid in rids:
                            if isinstance(rid, str):
                                direct_ids.add(rid)
            self._direct_room_ids = direct_ids

            joined = sync_data.get("rooms") or {}
            handles_map = account_data.get(HANDLES_KEY) if isinstance(account_data.get(HANDLES_KEY), dict) else {}
            labels_map = account_data.get(LABELS_KEY) if isinstance(account_data.get(LABELS_KEY), dict) else {}
            room_to_labels: dict[str, list[str]] = {}
            for lid, lobj in labels_map.items():
                if lid.startswith("_") or not isinstance(lobj, dict):
                    continue
                ltitle = lobj.get("title") or lobj.get("name") or lid
                for rid in lobj.get("rooms") or lobj.get("roomIds") or []:
                    if isinstance(rid, str):
                        room_to_labels.setdefault(rid, []).append(ltitle)

            rooms: dict[str, dict[str, Any]] = {}
            for room_id, rdata in joined.items():
                if rdata.get("membership") not in (None, "join"):
                    continue
                state_events = rdata.get("required_state") or []
                timeline_events = rdata.get("timeline") or []
                r_account = per_room_ad.get(room_id) or []

                raw_name = ""
                topic = ""
                alias = ""
                avatar_mxc = str(rdata.get("avatar") or "")
                is_space = False
                members: dict[str, str] = {}
                networks: set[str] = set()
                has_bridge_bot = False

                for hero in rdata.get("heroes") or []:
                    if isinstance(hero, dict):
                        uid = str(hero.get("user_id") or "")
                        if uid:
                            members[uid] = str(hero.get("displayname") or uid)
                            if _is_bridge_bot(uid):
                                has_bridge_bot = True
                            net = _detect_network_from_mxid(uid)
                            if net:
                                networks.add(net)

                for ev in state_events:
                    etype = ev.get("type")
                    content = ev.get("content") or {}
                    if etype == "m.room.name":
                        raw_name = str(content.get("name") or "")
                    elif etype == "m.room.topic":
                        topic = str(content.get("topic") or "")
                    elif etype == "m.room.canonical_alias":
                        alias = str(content.get("alias") or "")
                    elif etype == "m.room.avatar":
                        avatar_mxc = str(content.get("url") or avatar_mxc)
                    elif etype == "m.room.create":
                        if content.get("type") == "m.space":
                            is_space = True
                    elif etype == "m.room.member":
                        sk = ev.get("state_key") or ""
                        membership = content.get("membership", "")
                        if membership in ("join", "invite") and sk:
                            members[sk] = str(content.get("displayname") or sk)
                            if _is_bridge_bot(sk):
                                has_bridge_bot = True
                            net = _detect_network_from_mxid(sk)
                            if net:
                                networks.add(net)

                last_event_ts = int(rdata.get("bump_stamp") or 0)
                last_message_preview = ""
                for ev in timeline_events:
                    ts = ev.get("origin_server_ts") or 0
                    if ts >= last_event_ts:
                        last_event_ts = ts
                    if ev.get("type") == "m.room.message":
                        ev_content = ev.get("content") or {}
                        body = ev_content.get("body") or ""
                        last_message_preview = str(body)[:160]
                        dp_src = str(ev_content.get("fi.mau.double_puppet_source") or "").lower()
                        if "whatsapp" in dp_src:
                            networks.add("whatsapp")
                        elif "instagram" in dp_src or "meta" in dp_src:
                            networks.add("instagram")
                    sender = ev.get("sender") or ""
                    if sender:
                        net = _detect_network_from_mxid(sender)
                        if net:
                            networks.add(net)

                marked_unread = False
                tags: list[str] = []
                for ev in r_account:
                    if ev.get("type") == "m.marked_unread":
                        marked_unread = bool((ev.get("content") or {}).get("unread", False))
                    elif ev.get("type") == "m.tag":
                        tdict = (ev.get("content") or {}).get("tags") or {}
                        if isinstance(tdict, dict):
                            tags = list(tdict.keys())

                room_handles = handles_map.get(room_id) if isinstance(handles_map.get(room_id), dict) else {}
                if not networks:
                    if room_handles.get("whatsapp"):
                        networks.add("whatsapp")
                    if room_handles.get("instagram"):
                        networks.add("instagram")

                non_local_non_bot = [m for m in members if m != self.user_id and not _is_bridge_bot(m)]
                computed_name = (rdata.get("name") or "").strip() or raw_name.strip()
                if not computed_name:
                    if len(non_local_non_bot) == 1:
                        computed_name = members.get(non_local_non_bot[0]) or non_local_non_bot[0]
                    elif non_local_non_bot:
                        computed_name = ", ".join(members.get(m) or m for m in non_local_non_bot[:3])
                    else:
                        computed_name = alias or room_id

                joined_count = int(rdata.get("joined_count") or len(members))
                invited_count = int(rdata.get("invited_count") or 0)
                total_members = max(len(members), joined_count + invited_count)
                is_fake_dm = (not raw_name.strip()) and total_members <= 3 and has_bridge_bot and len(non_local_non_bot) >= 1
                is_direct = bool(rdata.get("is_dm")) or (room_id in self._direct_room_ids) or is_fake_dm
                network = sorted(networks)[0] if networks else None

                rooms[room_id] = {
                    "room_id": room_id,
                    "name": computed_name,
                    "raw_name": raw_name,
                    "topic": topic,
                    "alias": alias,
                    "avatar_mxc": avatar_mxc,
                    "is_space": is_space,
                    "is_direct_in_m_direct": room_id in self._direct_room_ids,
                    "is_fake_dm": is_fake_dm,
                    "is_dm": is_direct,
                    "has_bridge_bot": has_bridge_bot,
                    "network": network,
                    "networks": sorted(networks),
                    "handles": room_handles,
                    "labels": room_to_labels.get(room_id, []),
                    "tags": tags,
                    "member_count": total_members,
                    "members": members,
                    "notification_count": int(rdata.get("notification_count") or 0),
                    "highlight_count": int(rdata.get("highlight_count") or 0),
                    "marked_unread": marked_unread,
                    "last_event_ts": last_event_ts,
                    "last_event_time": _ts_to_iso(last_event_ts),
                    "last_message_preview": last_message_preview,
                }

            self._rooms_cache = rooms
            self._cache_ts = now

    async def get_merged_contacts(self, force_remote: bool = False) -> dict[str, dict[str, Any]]:
        if force_remote:
            merged: dict[str, dict[str, Any]] = {}
            for key in MERGE_KEYS:
                data = await self.get_account_data(key)
                if data:
                    merged.update(_parse_merged_contacts(data))
            return merged
        await self.ensure_cache()
        merged = {}
        for key in MERGE_KEYS:
            data = self._account_data_cache.get(key)
            if data:
                merged.update(_parse_merged_contacts(data))
        return merged

    async def get_merge_for_room(self, room_id: str, force_remote: bool = False) -> dict[str, Any] | None:
        contacts = await self.get_merged_contacts(force_remote=force_remote)
        for c in contacts.values():
            if room_id in c.get("roomIds", []):
                return c
        return None

    async def save_merged_contacts(self, contacts: dict[str, dict[str, Any]]) -> None:
        payload = _serialize_merged_contacts(contacts)
        for key in MERGE_KEYS:
            await self.set_account_data(key, payload)

    async def get_dossiers(self, force_remote: bool = False) -> dict[str, dict[str, Any]]:
        if force_remote:
            return _parse_dossiers(await self.get_account_data(DOSSIERS_KEY))
        await self.ensure_cache()
        return _parse_dossiers(self._account_data_cache.get(DOSSIERS_KEY))

    async def save_dossiers(self, dossiers: dict[str, dict[str, Any]]) -> None:
        await self.set_account_data(DOSSIERS_KEY, _serialize_dossiers(dossiers))

    async def get_raw_labels(self, force_remote: bool = False) -> dict[str, Any]:
        if force_remote:
            data = await self.get_account_data(LABELS_KEY)
            return data if isinstance(data, dict) else {}
        await self.ensure_cache()
        data = self._account_data_cache.get(LABELS_KEY)
        return dict(data) if isinstance(data, dict) else {}

    async def fetch_room_members(self, room_id: str) -> dict[str, str]:
        data = await self.request(
            "GET",
            f"/_matrix/client/v3/rooms/{_quote(room_id)}/joined_members",
            allow_404=True,
        )
        if not isinstance(data, dict):
            return {}
        joined = data.get("joined") or {}
        return {
            mxid: str((info or {}).get("display_name") or mxid)
            for mxid, info in joined.items()
        }

    async def fetch_room_messages_raw(
        self,
        room_id: str,
        limit: int = 50,
        since_ts: int = 0,
        before_token: str = "",
    ) -> tuple[list[dict[str, Any]], str | None]:
        events: list[dict[str, Any]] = []
        from_token = before_token or None
        target = max(1, min(limit, 500))

        while len(events) < target:
            page_limit = min(100, target - len(events))
            params: dict[str, Any] = {"dir": "b", "limit": page_limit}
            if from_token:
                params["from"] = from_token
            data = await self.request(
                "GET",
                f"/_matrix/client/v3/rooms/{_quote(room_id)}/messages",
                params=params,
            )
            chunk = data.get("chunk") or []
            if not chunk:
                break
            reached_past = False
            for ev in chunk:
                ts = ev.get("origin_server_ts") or 0
                if since_ts > 0 and ts < since_ts:
                    reached_past = True
                    break
                if ev.get("type") in ("m.room.message", "m.sticker", "m.room.encrypted"):
                    events.append(ev)
            next_token = data.get("end")
            if reached_past or not next_token or next_token == from_token:
                from_token = next_token
                break
            from_token = next_token

        events.reverse()
        return events, from_token

    def _summary_dict(self, room: dict[str, Any], merge_by_room: dict[str, dict[str, Any]]) -> dict[str, Any]:
        merge = merge_by_room.get(room["room_id"])
        return {
            "room_id": room["room_id"],
            "name": room["name"],
            "raw_name": room["raw_name"],
            "network": room["network"],
            "networks": room["networks"],
            "is_dm": room["is_dm"],
            "is_direct_in_m_direct": room["is_direct_in_m_direct"],
            "is_fake_dm": room["is_fake_dm"],
            "has_bridge_bot": room["has_bridge_bot"],
            "is_space": room["is_space"],
            "handles": room["handles"],
            "labels": room["labels"],
            "member_count": room["member_count"],
            "notification_count": room["notification_count"],
            "highlight_count": room["highlight_count"],
            "marked_unread": room["marked_unread"],
            "last_event_time": room["last_event_time"],
            "last_event_ts": room["last_event_ts"],
            "last_message_preview": room["last_message_preview"],
            "merged_contact_id": merge["id"] if merge else None,
            "merged_contact_name": merge["displayName"] if merge else None,
            "merged_sibling_room_ids": [r for r in merge["roomIds"] if r != room["room_id"]] if merge else [],
        }


_matrix = MatrixClient(HOMESERVER, USER_ID, ACCESS_TOKEN)


def _merge_index(contacts: dict[str, dict[str, Any]]) -> dict[str, dict[str, Any]]:
    idx: dict[str, dict[str, Any]] = {}
    for c in contacts.values():
        for rid in c.get("roomIds", []):
            idx[rid] = c
    return idx


@mcp.tool()
async def list_rooms(
    query: str = "",
    network: str = "",
    unread_only: bool = False,
    limit: int = 50,
    refresh: bool = False,
) -> dict[str, Any]:
    """List joined Matrix rooms sorted by most recent activity with Beeper network & merge info."""
    await _matrix.ensure_cache(force=refresh)
    contacts = await _matrix.get_merged_contacts()
    merge_by_room = _merge_index(contacts)
    q = query.strip().lower()
    net = network.strip().lower()

    results = []
    for room in _matrix._rooms_cache.values():
        if room["is_space"]:
            continue
        if unread_only and not (room["notification_count"] > 0 or room["highlight_count"] > 0 or room["marked_unread"]):
            continue
        if net and net not in [n.lower() for n in room["networks"]]:
            continue
        if q:
            merge = merge_by_room.get(room["room_id"])
            haystack = " ".join(
                [
                    room["name"],
                    room["raw_name"],
                    room["room_id"],
                    room["alias"],
                    merge["displayName"] if merge else "",
                    " ".join(str(v) for v in (room["handles"] or {}).values()),
                    " ".join(room["members"].keys()),
                    " ".join(room["members"].values()),
                ]
            ).lower()
            if q not in haystack:
                continue
        results.append(_matrix._summary_dict(room, merge_by_room))

    results.sort(key=lambda r: r["last_event_ts"] or 0, reverse=True)
    capped = results[: max(1, min(limit, 500))]
    return {"total_matches": len(results), "returned": len(capped), "rooms": capped}


@mcp.tool()
async def find_contact(query: str) -> dict[str, Any]:
    """Fuzzy search across room names, merged contacts, Instagram @handles, WhatsApp phones, and MXIDs."""
    await _matrix.ensure_cache()
    contacts = await _matrix.get_merged_contacts()
    merge_by_room = _merge_index(contacts)
    tokens = [t for t in re.split(r"\s+", query.strip().lower()) if t]
    if not tokens:
        return {"matches": [], "merged_contacts": []}

    room_matches = []
    for room in _matrix._rooms_cache.values():
        if room["is_space"]:
            continue
        merge = merge_by_room.get(room["room_id"])
        fields = [
            room["name"],
            room["raw_name"],
            room["room_id"],
            room["alias"],
            merge["displayName"] if merge else "",
            " ".join(str(v) for v in (room["handles"] or {}).values()),
            " ".join(room["members"].keys()),
            " ".join(room["members"].values()),
        ]
        blob = " ".join(fields).lower()
        score = 0
        if all(t in blob for t in tokens):
            score += 50
        else:
            hits = sum(1 for t in tokens if t in blob)
            if hits == 0:
                continue
            score += hits * 15
        if query.strip().lower() in room["name"].lower():
            score += 40
        if merge and query.strip().lower() in merge["displayName"].lower():
            score += 35
        if room["is_dm"]:
            score += 10
        entry = _matrix._summary_dict(room, merge_by_room)
        entry["match_score"] = score
        room_matches.append(entry)

    room_matches.sort(key=lambda r: (r["match_score"], r["last_event_ts"] or 0), reverse=True)

    merged_matches = []
    for c in contacts.values():
        blob = f"{c['displayName']} {' '.join(c['roomIds'])} {c.get('customInstagramHandle', '')} {c.get('customWhatsAppPhone', '')}".lower()
        if any(t in blob for t in tokens):
            merged_matches.append(c)

    return {
        "query": query,
        "room_matches": room_matches[:30],
        "merged_contacts": merged_matches[:20],
    }


@mcp.tool()
async def get_room_details(room_id: str) -> dict[str, Any]:
    """Get full metadata for a room: members, network, handles, merged siblings, labels, and dossier."""
    await _matrix.ensure_cache()
    room = _matrix._rooms_cache.get(room_id)
    members = await _matrix.fetch_room_members(room_id)
    contacts = await _matrix.get_merged_contacts()
    merge_by_room = _merge_index(contacts)
    merge = merge_by_room.get(room_id)
    dossiers = await _matrix.get_dossiers()
    dossier = dossiers.get(merge["id"]) if merge else None
    if dossier is None:
        dossier = dossiers.get(room_id)
    if dossier is None and merge:
        for rid in merge.get("roomIds", []):
            if rid in dossiers:
                dossier = dossiers[rid]
                break

    if room:
        info = _matrix._summary_dict(room, merge_by_room)
        info["topic"] = room["topic"]
        info["alias"] = room["alias"]
        info["avatar_mxc"] = room["avatar_mxc"]
        info["tags"] = room["tags"]
    else:
        info = {"room_id": room_id}

    info["members"] = [{"user_id": k, "display_name": v, "network": _detect_network_from_mxid(k), "is_bot": _is_bridge_bot(k)} for k, v in members.items()]
    info["member_count"] = len(members)
    info["merged_contact"] = merge
    info["dossier"] = dossier
    return info


@mcp.tool()
async def get_room_messages(
    room_id: str,
    limit: int = 50,
    include_merged_siblings: bool = True,
    since_iso: str = "",
    before_token: str = "",
) -> dict[str, Any]:
    """Read chronological messages from a room (optionally interleaving merged sibling rooms)."""
    await _matrix.ensure_cache()
    since_ts = _iso_to_ts(since_iso) if since_iso else 0
    target_room_ids = [room_id]
    merge = None
    if include_merged_siblings:
        merge = await _matrix.get_merge_for_room(room_id)
        if merge:
            for sid in merge.get("roomIds", []):
                if sid not in target_room_ids:
                    target_room_ids.append(sid)

    all_messages: list[dict[str, Any]] = []
    next_tokens: dict[str, str | None] = {}

    for rid in target_room_ids:
        room = _matrix._rooms_cache.get(rid) or {}
        rname = room.get("name") or rid
        rnet = room.get("network")
        members = dict(room.get("members") or {})
        try:
            fetched_members = await _matrix.fetch_room_members(rid)
            members.update(fetched_members)
        except Exception:
            pass
        token_arg = before_token if rid == room_id else ""
        events, end_tok = await _matrix.fetch_room_messages_raw(rid, limit=limit, since_ts=since_ts, before_token=token_arg)
        next_tokens[rid] = end_tok
        for ev in events:
            all_messages.append(_format_event(ev, members, rid, rname, rnet))

    all_messages.sort(key=lambda m: m.get("timestamp_ms") or 0)
    if len(target_room_ids) > 1 and len(all_messages) > limit:
        all_messages = all_messages[-limit:]

    return {
        "room_id": room_id,
        "queried_room_ids": target_room_ids,
        "merged_contact_name": merge["displayName"] if merge else None,
        "count": len(all_messages),
        "before_tokens": next_tokens,
        "messages": all_messages,
    }


@mcp.tool()
async def search_messages(
    query: str,
    room_id: str = "",
    max_rooms: int = 25,
    messages_per_room: int = 60,
) -> dict[str, Any]:
    """Search message text inside a specific room or across the most recent rooms."""
    q = query.strip().lower()
    if not q:
        return {"query": query, "matches": []}
    await _matrix.ensure_cache()

    if room_id:
        candidate_ids = [room_id]
    else:
        ordered = sorted(
            (r for r in _matrix._rooms_cache.values() if not r["is_space"]),
            key=lambda r: r["last_event_ts"] or 0,
            reverse=True,
        )
        candidate_ids = [r["room_id"] for r in ordered[: max(1, min(max_rooms, 100))]]

    matches: list[dict[str, Any]] = []
    for rid in candidate_ids:
        room = _matrix._rooms_cache.get(rid) or {}
        rname = room.get("name") or rid
        rnet = room.get("network")
        members = dict(room.get("members") or {})
        try:
            events, _ = await _matrix.fetch_room_messages_raw(rid, limit=messages_per_room)
        except Exception:
            continue
        for ev in events:
            body = str((ev.get("content") or {}).get("body") or "")
            if q in body.lower():
                matches.append(_format_event(ev, members, rid, rname, rnet))

    matches.sort(key=lambda m: m.get("timestamp_ms") or 0, reverse=True)
    return {"query": query, "rooms_searched": len(candidate_ids), "match_count": len(matches), "matches": matches[:100]}


@mcp.tool()
async def get_unread_summary(include_messages: bool = False, messages_per_room: int = 10) -> dict[str, Any]:
    """List all unread or manually marked-unread rooms, optionally with recent messages."""
    await _matrix.ensure_cache(force=True)
    contacts = await _matrix.get_merged_contacts()
    merge_by_room = _merge_index(contacts)

    unread = []
    for room in _matrix._rooms_cache.values():
        if room["is_space"]:
            continue
        if room["notification_count"] > 0 or room["highlight_count"] > 0 or room["marked_unread"]:
            entry = _matrix._summary_dict(room, merge_by_room)
            if include_messages:
                try:
                    events, _ = await _matrix.fetch_room_messages_raw(room["room_id"], limit=messages_per_room)
                    entry["recent_messages"] = [
                        _format_event(ev, room["members"], room["room_id"], room["name"], room["network"])
                        for ev in events
                    ]
                except Exception as exc:
                    entry["recent_messages_error"] = str(exc)
            unread.append(entry)

    unread.sort(key=lambda r: r["last_event_ts"] or 0, reverse=True)
    return {"unread_count": len(unread), "rooms": unread}


@mcp.tool()
async def send_message(
    room_id: str,
    body: str,
    reply_to_event_id: str = "",
    html_body: str = "",
) -> dict[str, Any]:
    """Send a text message (optionally HTML or replying to an event) to a Matrix room."""
    txn_id = f"mcp_{int(time.time() * 1000)}_{uuid.uuid4().hex[:8]}"
    content: dict[str, Any] = {"msgtype": "m.text", "body": body}
    if html_body:
        content["format"] = "org.matrix.custom.html"
        content["formatted_body"] = html_body
    if reply_to_event_id:
        content["m.relates_to"] = {"m.in_reply_to": {"event_id": reply_to_event_id}}
    res = await _matrix.request(
        "PUT",
        f"/_matrix/client/v3/rooms/{_quote(room_id)}/send/m.room.message/{_quote(txn_id)}",
        json_body=content,
    )
    return {"ok": True, "room_id": room_id, "event_id": res.get("event_id")}


@mcp.tool()
async def send_reaction(room_id: str, event_id: str, emoji: str) -> dict[str, Any]:
    """Send an emoji reaction (m.reaction) to a message event."""
    txn_id = f"mcp_react_{int(time.time() * 1000)}_{uuid.uuid4().hex[:8]}"
    content = {
        "m.relates_to": {
            "rel_type": "m.annotation",
            "event_id": event_id,
            "key": emoji,
        }
    }
    res = await _matrix.request(
        "PUT",
        f"/_matrix/client/v3/rooms/{_quote(room_id)}/send/m.reaction/{_quote(txn_id)}",
        json_body=content,
    )
    return {"ok": True, "room_id": room_id, "target_event_id": event_id, "emoji": emoji, "reaction_event_id": res.get("event_id")}


@mcp.tool()
async def mark_as_read(room_id: str, event_id: str = "") -> dict[str, Any]:
    """Send a read receipt for a room (defaults to the latest event) and clear m.marked_unread."""
    target_event_id = event_id
    if not target_event_id:
        events, _ = await _matrix.fetch_room_messages_raw(room_id, limit=1)
        if not events:
            return {"ok": False, "error": "No events found to mark as read."}
        target_event_id = events[-1].get("event_id", "")
    await _matrix.request(
        "POST",
        f"/_matrix/client/v3/rooms/{_quote(room_id)}/receipt/m.read/{_quote(target_event_id)}",
        json_body={},
    )
    try:
        await _matrix.request(
            "PUT",
            f"/_matrix/client/v3/user/{_quote(USER_ID)}/rooms/{_quote(room_id)}/account_data/m.marked_unread",
            json_body={"unread": False},
        )
    except Exception:
        pass
    return {"ok": True, "room_id": room_id, "event_id": target_event_id}


@mcp.tool()
async def download_media(mxc_url: str, save_path: str = "") -> dict[str, Any]:
    """Download an mxc:// media URL from Tuwunel to a local file."""
    if not mxc_url.startswith("mxc://"):
        return {"ok": False, "error": f"Invalid mxc URL: {mxc_url}"}
    parts = mxc_url[6:].split("/", 1)
    if len(parts) != 2 or not parts[0] or not parts[1]:
        return {"ok": False, "error": f"Malformed mxc URL: {mxc_url}"}
    server_name, media_id = parts
    resp = await _matrix._http().get(
        f"/_matrix/client/v1/media/download/{_quote(server_name)}/{_quote(media_id)}"
    )
    resp.raise_for_status()
    content_type = resp.headers.get("content-type", "application/octet-stream").split(";")[0].strip()
    ext = mimetypes.guess_extension(content_type) or ".bin"
    if save_path:
        dest = Path(save_path).expanduser()
        dest.parent.mkdir(parents=True, exist_ok=True)
    else:
        DEFAULT_MEDIA_DIR.mkdir(parents=True, exist_ok=True)
        safe_id = re.sub(r"[^a-zA-Z0-9_-]", "_", media_id)
        dest = DEFAULT_MEDIA_DIR / f"{safe_id}{ext}"
    dest.write_bytes(resp.content)
    return {
        "ok": True,
        "mxc_url": mxc_url,
        "path": str(dest),
        "content_type": content_type,
        "size_bytes": len(resp.content),
    }


@mcp.tool()
async def upload_and_send_media(room_id: str, file_path: str, caption: str = "") -> dict[str, Any]:
    """Upload a local file to Tuwunel and send it to a room (image, audio, video, or file)."""
    path = Path(file_path).expanduser()
    if not path.is_file():
        return {"ok": False, "error": f"File not found: {file_path}"}
    data = path.read_bytes()
    content_type = mimetypes.guess_type(path.name)[0] or "application/octet-stream"
    upload_res = await _matrix.request(
        "POST",
        "/_matrix/media/v3/upload",
        params={"filename": path.name},
        content=data,
        headers={"Content-Type": content_type},
    )
    mxc_url = upload_res.get("content_uri")
    if not mxc_url:
        return {"ok": False, "error": f"Upload did not return content_uri: {upload_res}"}

    if content_type.startswith("image/"):
        msgtype = "m.image"
    elif content_type.startswith("audio/"):
        msgtype = "m.audio"
    elif content_type.startswith("video/"):
        msgtype = "m.video"
    else:
        msgtype = "m.file"

    txn_id = f"mcp_media_{int(time.time() * 1000)}_{uuid.uuid4().hex[:8]}"
    content: dict[str, Any] = {
        "msgtype": msgtype,
        "body": caption or path.name,
        "url": mxc_url,
        "info": {"mimetype": content_type, "size": len(data)},
    }
    send_res = await _matrix.request(
        "PUT",
        f"/_matrix/client/v3/rooms/{_quote(room_id)}/send/m.room.message/{_quote(txn_id)}",
        json_body=content,
    )
    return {"ok": True, "room_id": room_id, "event_id": send_res.get("event_id"), "mxc_url": mxc_url, "msgtype": msgtype}


@mcp.tool()
async def list_merged_contacts() -> dict[str, Any]:
    """List all Beeper merged contacts from Matrix account data."""
    contacts = await _matrix.get_merged_contacts(force_remote=True)
    return {"count": len(contacts), "contacts": list(contacts.values())}


@mcp.tool()
async def merge_rooms(room_ids: list[str], display_name: str) -> dict[str, Any]:
    """Merge multiple Matrix room IDs into a unified contact across all Beeper merge keys."""
    clean_ids = list(dict.fromkeys(r.strip() for r in room_ids if r and r.strip()))
    if len(clean_ids) < 2:
        return {"ok": False, "error": "Provide at least 2 distinct room_ids to merge."}

    contacts = await _matrix.get_merged_contacts(force_remote=True)
    existing_id = None
    for mid, c in contacts.items():
        if any(rid in c.get("roomIds", []) for rid in clean_ids):
            existing_id = mid
            break

    if existing_id:
        existing = contacts[existing_id]
        merged_rooms = list(dict.fromkeys(existing["roomIds"] + clean_ids))
        updated = {
            **existing,
            "displayName": display_name.strip() or existing["displayName"],
            "roomIds": merged_rooms,
        }
        contacts[existing_id] = updated
        target_id = existing_id
    else:
        target_id = str(uuid.uuid4())
        contacts[target_id] = {
            "id": target_id,
            "displayName": display_name.strip() or "Contacto",
            "roomIds": clean_ids,
            "createdAt": int(time.time()),
        }

    await _matrix.save_merged_contacts(contacts)
    await _matrix.ensure_cache(force=True)
    return {"ok": True, "merge_id": target_id, "contact": contacts[target_id]}


@mcp.tool()
async def unmerge_room(merge_id: str, room_id: str) -> dict[str, Any]:
    """Remove a room from a merged contact (deletes the merge if <= 1 room remains)."""
    contacts = await _matrix.get_merged_contacts(force_remote=True)
    contact = contacts.get(merge_id)
    if not contact:
        return {"ok": False, "error": f"Merge ID not found: {merge_id}"}
    remaining = [r for r in contact.get("roomIds", []) if r != room_id]
    if len(remaining) <= 1:
        contacts.pop(merge_id, None)
        deleted = True
    else:
        contacts[merge_id] = {**contact, "roomIds": remaining}
        deleted = False
    await _matrix.save_merged_contacts(contacts)
    await _matrix.ensure_cache(force=True)
    return {"ok": True, "merge_id": merge_id, "deleted": deleted, "remaining_rooms": remaining}


@mcp.tool()
async def get_contact_dossier(room_id: str) -> dict[str, Any]:
    """Fetch the Beeper contact dossier for a room (or its merged contact)."""
    dossiers = await _matrix.get_dossiers(force_remote=True)
    if room_id in dossiers:
        return {"ok": True, "dossier": dossiers[room_id]}
    merge = await _matrix.get_merge_for_room(room_id, force_remote=True)
    if merge:
        if merge["id"] in dossiers:
            return {"ok": True, "dossier": dossiers[merge["id"]], "merge_id": merge["id"]}
        for sid in merge.get("roomIds", []):
            if sid in dossiers:
                return {"ok": True, "dossier": dossiers[sid], "merge_id": merge["id"]}
    return {"ok": True, "dossier": None}


@mcp.tool()
async def update_contact_dossier(
    room_id: str,
    education: str | None = None,
    occupation: str | None = None,
    location: str | None = None,
    birthday: str | None = None,
    key_events: list[str] | None = None,
    notes: str | None = None,
) -> dict[str, Any]:
    """Update or create a contact dossier stored in com.beeper.contact_dossiers."""
    dossiers = await _matrix.get_dossiers(force_remote=True)
    merge = await _matrix.get_merge_for_room(room_id, force_remote=True)
    target_id = merge["id"] if merge else room_id
    existing = dict(dossiers.get(target_id) or dossiers.get(room_id) or {"id": target_id, "keyEvents": []})

    existing["id"] = target_id
    if education is not None:
        existing["education"] = education
    if occupation is not None:
        existing["occupation"] = occupation
    if location is not None:
        existing["location"] = location
    if birthday is not None:
        existing["birthday"] = birthday
    if key_events is not None:
        existing["keyEvents"] = key_events
    if notes is not None:
        existing["notes"] = notes
    existing["lastUpdated"] = int(time.time())

    dossiers[target_id] = existing
    await _matrix.save_dossiers(dossiers)
    return {"ok": True, "dossier": existing}


@mcp.tool()
async def list_labels() -> dict[str, Any]:
    """List all Beeper labels (com.beeper.labels) and hidden networks."""
    raw = await _matrix.get_raw_labels(force_remote=True)
    hidden = raw.get("_hidden_networks") if isinstance(raw.get("_hidden_networks"), list) else []
    labels = []
    for lid, obj in raw.items():
        if lid == "_hidden_networks" or not isinstance(obj, dict):
            continue
        labels.append(
            {
                "id": lid,
                "title": obj.get("title") or obj.get("name") or lid,
                "emoji": obj.get("emoji"),
                "isShownInInbox": obj.get("isShownInInbox", True),
                "rooms": obj.get("rooms") or obj.get("roomIds") or [],
            }
        )
    return {"count": len(labels), "labels": labels, "hidden_networks": hidden}


@mcp.tool()
async def set_room_labels(room_id: str, labels: list[str]) -> dict[str, Any]:
    """Assign a room to the specified Beeper label IDs or titles (creates missing labels if needed)."""
    raw = await _matrix.get_raw_labels(force_remote=True)
    desired = [l.strip() for l in labels if l and l.strip()]
    desired_lower = {l.lower(): l for l in desired}

    matched_keys: set[str] = set()
    for lid, obj in list(raw.items()):
        if lid == "_hidden_networks" or not isinstance(obj, dict):
            continue
        title = str(obj.get("title") or obj.get("name") or lid)
        rooms = list(obj.get("rooms") or obj.get("roomIds") or [])
        should_have = lid.lower() in desired_lower or title.lower() in desired_lower
        if should_have:
            matched_keys.add(lid.lower())
            matched_keys.add(title.lower())
            if room_id not in rooms:
                rooms.append(room_id)
        else:
            rooms = [r for r in rooms if r != room_id]
        obj["rooms"] = rooms
        raw[lid] = obj

    for key_lower, original_title in desired_lower.items():
        if key_lower not in matched_keys:
            new_id = re.sub(r"[^a-z0-9_-]+", "_", key_lower).strip("_") or str(uuid.uuid4())[:8]
            raw[new_id] = {
                "title": original_title,
                "emoji": None,
                "rooms": [room_id],
                "isShownInInbox": True,
                "createdAt": int(time.time() * 1000),
            }

    await _matrix.set_account_data(LABELS_KEY, raw)
    await _matrix.ensure_cache(force=True)
    return {"ok": True, "room_id": room_id, "labels": desired}


@mcp.tool()
async def transcribe_audio(mxc_url: str, room_id: str = "", room_name: str = "") -> dict[str, Any]:
    """Transcribe an audio message (mxc://) via the server's Gemini Web endpoint (no API fallback)."""
    payload: dict[str, Any] = {
        "audioMxc": mxc_url,
        "roomId": room_id,
        "roomName": room_name or "audio",
        "query": "Transcribe este audio fielmente.",
    }
    res = await _matrix.request(
        "POST",
        "/_api/gemini/chat",
        json_body=payload,
    )
    if isinstance(res, dict):
        return res
    return {"ok": False, "error": f"Unexpected response: {res!r}"}


PERSONAL_MEMORY_KEY = "com.beeper.personal_memory"


@mcp.tool()
async def get_phone_contact(query: str, limit: int = 15) -> dict[str, Any]:
    """Search real phone contacts stored in Radicale CardDAV (638+ vCards)."""
    return await _matrix.request(
        "GET",
        "/_api/dav/contacts",
        params={"query": query, "limit": limit},
    )


@mcp.tool()
async def update_contact_note(query: str, note: str, append: bool = True) -> dict[str, Any]:
    """Append or replace the NOTE field on a real Radicale CardDAV phone contact."""
    return await _matrix.request(
        "POST",
        "/_api/dav/contacts/note",
        json_body={"query": query, "note": note, "append": append},
    )


@mcp.tool()
async def list_calendar_events(days_ahead: int = 7) -> dict[str, Any]:
    """List upcoming calendar events (VEVENT) and open tasks (VTODO) from Radicale CalDAV."""
    return await _matrix.request(
        "GET",
        "/_api/dav/calendar",
        params={"days_ahead": days_ahead},
    )


@mcp.tool()
async def create_calendar_event(
    summary: str,
    start_iso: str,
    end_iso: str = "",
    description: str = "",
) -> dict[str, Any]:
    """Create a calendar event (VEVENT) in Radicale CalDAV."""
    return await _matrix.request(
        "POST",
        "/_api/dav/calendar/event",
        json_body={
            "summary": summary,
            "start_iso": start_iso,
            "end_iso": end_iso,
            "description": description,
        },
    )


@mcp.tool()
async def add_task_note(summary: str, due_iso: str = "", notes: str = "") -> dict[str, Any]:
    """Create a task / reminder (VTODO) in Radicale CalDAV."""
    return await _matrix.request(
        "POST",
        "/_api/dav/calendar/task",
        json_body={"summary": summary, "due_iso": due_iso, "notes": notes},
    )


@mcp.tool()
async def get_personal_memory() -> dict[str, Any]:
    """Read personal notes and contact aliases stored in com.beeper.personal_memory."""
    data = await _matrix.get_account_data(PERSONAL_MEMORY_KEY)
    if isinstance(data, dict):
        return data
    return {"notes": [], "aliases": {}}


@mcp.tool()
async def save_personal_memory(
    note: str = "",
    category: str = "general",
    alias_key: str = "",
    alias_value: str = "",
) -> dict[str, Any]:
    """Save a persistent personal note or contact alias in com.beeper.personal_memory."""
    mem = await get_personal_memory()
    notes = list(mem.get("notes") or [])
    aliases = dict(mem.get("aliases") or {})
    if note.strip():
        notes.append(
            {
                "text": note.strip(),
                "category": category.strip() or "general",
                "created_at": dt.datetime.now(dt.timezone.utc).isoformat(timespec="seconds"),
            }
        )
        notes = notes[-100:]
    if alias_key.strip() and alias_value.strip():
        aliases[alias_key.strip().lower()] = alias_value.strip()
    updated = {"notes": notes, "aliases": aliases}
    await _matrix.set_account_data(PERSONAL_MEMORY_KEY, updated)
    return {"ok": True, "notes_count": len(notes), "aliases_count": len(aliases)}


def main() -> None:
    mcp.run(transport="stdio")


if __name__ == "__main__":
    main()
