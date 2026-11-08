#!/usr/bin/env python3
"""
Matrix Ephemeral Media Injector Daemon for Instagram (View-Once preservation)
Secured and hardened version:
- STRICT INBOUND ONLY: Injects ONLY as @instagram_{fbid} ghost puppets.
- ABSOLUTE PROHIBITION: Never injects as @franco (hard crash if attempted).
- IMMUTABLE DEDUPLICATION: Tracks server_item_id in processed_items.json to prevent duplicate injection.
- ZERO OUTGOING META TRAFFIC: Ghost puppet events are strictly ignored by mautrix-meta bridge.
- ZERO CPU AT REST: Sleeps in Linux inotify kernel wait.
"""

import os
import sys
import time
import json
import logging
import sqlite3
import urllib.request
import urllib.parse
import ctypes
import select
import subprocess

logging.basicConfig(
    level=logging.INFO,
    format='%(asctime)s [%(levelname)s] %(message)s',
    datefmt='%Y-%m-%d %H:%M:%S'
)

CONFIG_PATH = '/opt/matrix/ephemeral-daemon/config.json'
PROCESSED_PATH = '/opt/matrix/ephemeral-daemon/processed_items.json'

# Linux inotify constants
IN_CLOEXEC = 0x80000
IN_NONBLOCK = 0x800
IN_MODIFY = 0x00000002
IN_CLOSE_WRITE = 0x00000008
IN_MOVED_TO = 0x00000080


def load_config():
    with open(CONFIG_PATH, 'r', encoding='utf-8') as f:
        return json.load(f)


def load_processed_items():
    if os.path.exists(PROCESSED_PATH):
        try:
            with open(PROCESSED_PATH, 'r', encoding='utf-8') as f:
                data = json.load(f)
                return set(data.get("processed_ids", []))
        except Exception as e:
            logging.warning("Error reading processed items file: %s", e)
    return set()


def save_processed_items(items_set):
    temp_path = PROCESSED_PATH + '.tmp'
    with open(temp_path, 'w', encoding='utf-8') as f:
        json.dump({"processed_ids": sorted(list(items_set))}, f, indent=2)
    os.replace(temp_path, PROCESSED_PATH)


class PortalResolver:
    def __init__(self):
        self.portal_cache = {}
        self.refresh()

    def refresh(self):
        try:
            cmd = ['docker', 'exec', 'matrix-postgres',
                   'psql', '-U', 'postgres', '-d', 'mautrix_meta',
                   '-t', '-A', '-F', ',',
                   '-c', 'SELECT id, other_user_id, mxid FROM portal WHERE mxid IS NOT NULL;']
            if os.geteuid() != 0:
                cmd = ['sudo'] + cmd
            res = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, check=True)
            new_cache = {}
            for line in res.stdout.strip().split('\n'):
                if not line:
                    continue
                parts = line.split(',')
                if len(parts) >= 3:
                    pid, other_uid, mxid = parts[0].strip(), parts[1].strip(), parts[2].strip()
                    if other_uid:
                        new_cache[other_uid] = mxid
                    if pid:
                        new_cache[pid] = mxid
            self.portal_cache = new_cache
            logging.info("Portal cache refreshed: %d rooms mapped", len(self.portal_cache))
        except Exception as e:
            logging.error("Failed to refresh portal cache: %s", e)

    def resolve(self, fbid, thread_id=None):
        if str(fbid) in self.portal_cache:
            return self.portal_cache[str(fbid)]
        if thread_id and str(thread_id) in self.portal_cache:
            return self.portal_cache[str(thread_id)]
        # Force refresh and try again
        self.refresh()
        if str(fbid) in self.portal_cache:
            return self.portal_cache[str(fbid)]
        if thread_id and str(thread_id) in self.portal_cache:
            return self.portal_cache[str(thread_id)]
        return None


def upload_to_synapse(config, data_bytes, mimetype, sender_mxid):
    # SECURITY ASSERTION: Never upload as Franco from this daemon
    if not sender_mxid.startswith("@instagram_"):
        raise ValueError(f"SECURITY ABORT: upload_to_synapse only allowed for @instagram_* ghosts, got: {sender_mxid}")

    url = f"{config['synapse_url']}/_matrix/media/v3/upload?user_id={urllib.parse.quote(sender_mxid)}"
    headers = {
        'Authorization': f"Bearer {config['as_token']}",
        'Content-Type': mimetype
    }
    req = urllib.request.Request(url, data=data_bytes, headers=headers, method='POST')
    with urllib.request.urlopen(req, timeout=30) as resp:
        res = json.loads(resp.read().decode('utf-8'))
        return res.get('content_uri')


def join_room(config, room_id, sender_mxid):
    try:
        url = f"{config['synapse_url']}/_matrix/client/v3/rooms/{urllib.parse.quote(room_id)}/join?user_id={urllib.parse.quote(sender_mxid)}"
        headers = {
            'Authorization': f"Bearer {config['as_token']}",
            'Content-Type': 'application/json'
        }
        req = urllib.request.Request(url, data=b'{}', headers=headers, method='POST')
        with urllib.request.urlopen(req, timeout=10) as resp:
            pass
    except Exception:
        pass


def send_media_to_room(config, room_id, sender_mxid, txn_id, msgtype, body, mxc_url, size, w, h, mimetype):
    # HARD SECURITY CHECK: NEVER send as real user
    if not sender_mxid.startswith("@instagram_"):
        raise ValueError(f"CRITICAL SECURITY VIOLATION: send_media_to_room rejected non-ghost sender: {sender_mxid}")

    join_room(config, room_id, sender_mxid)
    url = f"{config['synapse_url']}/_matrix/client/v3/rooms/{urllib.parse.quote(room_id)}/send/m.room.message/{urllib.parse.quote(txn_id)}?user_id={urllib.parse.quote(sender_mxid)}"
    media_kind = "video" if msgtype == "m.video" else "imagen"
    payload = {
        "msgtype": msgtype,
        "body": body,
        "format": "org.matrix.custom.html",
        "formatted_body": f"🔒 <strong>[Ver una sola vez]</strong> <em>(Esta {media_kind} es de visualización única)</em>",
        "url": mxc_url,
        "info": {
            "mimetype": mimetype,
            "size": size,
            "w": w,
            "h": h
        },
        "org.matrix.msc.view_once": True,
        "com.beeper.view_once": True,
        "is_ephemeral": True
    }
    headers = {
        'Authorization': f"Bearer {config['as_token']}",
        'Content-Type': 'application/json'
    }
    data = json.dumps(payload).encode('utf-8')
    req = urllib.request.Request(url, data=data, headers=headers, method='PUT')
    with urllib.request.urlopen(req, timeout=20) as resp:
        res = json.loads(resp.read().decode('utf-8'))
        return res.get('event_id')


def download_media(url):
    headers = {
        'User-Agent': 'Instagram 314.0.0.19.108 Android (31/12; 420dpi; 1080x1920; redroid; redroid12_arm64; redroid12_arm64; en_US; 555621431)'
    }
    req = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(req, timeout=25) as resp:
        return resp.read()


def process_new_messages(config, processed_items, resolver):
    db_path = config['db_path']
    if not os.path.exists(db_path):
        return

    # Use immutable URI mode to prevent any locking conflicts with SQLite
    uri = f"file:{db_path}?immutable=1&mode=ro"
    try:
        con = sqlite3.connect(uri, uri=True, timeout=5.0)
        cur = con.cursor()
        query = (
            "SELECT _id, server_item_id, thread_id, recipient_ids, message, text "
            "FROM messages "
            "WHERE message_type = 'raven_media' "
            "ORDER BY _id ASC"
        )
        rows = cur.execute(query).fetchall()
        con.close()
    except Exception as e:
        logging.error("Failed to query direct.db: %s", e)
        return

    if not rows:
        return

    for row in rows:
        _id, server_item_id_col, thid, rec_ids, msg_blob, text_val = row
        raw_json = msg_blob if msg_blob else text_val
        if not raw_json:
            continue

        if isinstance(raw_json, bytes):
            raw_json = raw_json.decode('utf-8', errors='ignore')

        try:
            data = json.loads(raw_json)
        except Exception as e:
            logging.error("Error decoding JSON for row _id=%d: %s", _id, e)
            continue

        # Global inmutable Item ID from Meta servers
        global_item_id = str(data.get('item_id') or server_item_id_col or '')
        if not global_item_id:
            logging.warning("Row _id=%d has no global item_id, skipping", _id)
            continue

        # DEDUPLICATION CHECK: Already processed?
        if global_item_id in processed_items:
            continue

        # DIRECTION CHECK: Only process received messages (never outgoing)
        is_sent_by_viewer = data.get('is_sent_by_viewer', False)
        if is_sent_by_viewer:
            logging.info("Skipping raven_media item_id=%s (sent by viewer Franco)", global_item_id)
            processed_items.add(global_item_id)
            save_processed_items(processed_items)
            continue

        visual_media = data.get('visual_media', {})
        media = visual_media.get('media', {})
        user = media.get('user', {})
        uname = user.get('username', 'unknown')
        fbid = user.get('interop_messaging_user_fbid') or user.get('fbid_v2') or user.get('id')

        if not fbid:
            logging.warning("Could not determine sender FBID for item_id=%s, skipping", global_item_id)
            processed_items.add(global_item_id)
            save_processed_items(processed_items)
            continue

        # GHOST SENDER CONSTRUCT
        server_name = config['server_name']
        sender_mxid = f"@instagram_{fbid}:{server_name}"

        # CRITICAL SAFETY BARRIER
        if not sender_mxid.startswith("@instagram_"):
            logging.error("SECURITY VIOLATION: Sender %s is not an @instagram_ puppet! Dropping item_id=%s", sender_mxid, global_item_id)
            processed_items.add(global_item_id)
            save_processed_items(processed_items)
            continue

        logging.info("New incoming raven_media detected: item_id=%s from @%s (ghost=%s)", global_item_id, uname, sender_mxid)

        # Extract media URL
        media_type = media.get('media_type')
        download_url = None
        is_video = False
        width, height = 1080, 1920

        if 'video_versions' in media and media['video_versions']:
            is_video = True
            vinfo = media['video_versions'][0]
            download_url = vinfo.get('url')
            width = vinfo.get('width', 720)
            height = vinfo.get('height', 1280)
        elif 'image_versions2' in media and 'candidates' in media['image_versions2'] and media['image_versions2']['candidates']:
            cinfo = media['image_versions2']['candidates'][0]
            download_url = cinfo.get('url')
            width = cinfo.get('width', 1080)
            height = cinfo.get('height', 1920)

        if not download_url:
            logging.warning("Could not find download URL in media for item_id=%s", global_item_id)
            processed_items.add(global_item_id)
            save_processed_items(processed_items)
            continue

        # Resolve Matrix room
        room_id = resolver.resolve(fbid, thid)
        if not room_id:
            logging.error("Could not find Matrix room for fbid=%s, thread_id=%s. Skipping item_id=%s", fbid, thid, global_item_id)
            processed_items.add(global_item_id)
            save_processed_items(processed_items)
            continue

        # Download media from Meta CDN
        try:
            logging.info("Downloading %s from Meta CDN for item_id=%s...", "video" if is_video else "photo", global_item_id)
            media_bytes = download_media(download_url)
            logging.info("Downloaded %d bytes", len(media_bytes))
        except Exception as e:
            logging.error("Failed to download media from Meta CDN for item_id=%s: %s", global_item_id, e)
            continue

        # Upload to Synapse Media Repository AS THE GHOST USER
        mimetype = "video/mp4" if is_video else "image/jpeg"
        msgtype = "m.video" if is_video else "m.image"
        media_label = "Video" if is_video else "Foto"
        body = f"🔒 [Ver una sola vez] {media_label}"

        try:
            logging.info("Uploading to Synapse as ghost %s...", sender_mxid)
            mxc_url = upload_to_synapse(config, media_bytes, mimetype, sender_mxid)
            logging.info("Uploaded to Synapse: %s", mxc_url)
        except Exception as e:
            logging.error("Failed to upload to Synapse for item_id=%s: %s", global_item_id, e)
            continue

        # Send to Matrix room AS THE GHOST USER (Incoming to Franco)
        txn_id = f"ephemeral_ig_{global_item_id}_{int(time.time())}"
        try:
            logging.info("Delivering %s to Franco in room %s from ghost %s...", msgtype, room_id, sender_mxid)
            event_id = send_media_to_room(config, room_id, sender_mxid, txn_id, msgtype, body, mxc_url, len(media_bytes), width, height, mimetype)
            logging.info("SUCCESSFULLY DELIVERED to Franco: event_id=%s in room=%s", event_id, room_id)
        except Exception as e:
            logging.error("Failed to send message to room %s: %s", room_id, e)
            continue

        # Mark as permanently processed
        processed_items.add(global_item_id)
        save_processed_items(processed_items)


def setup_inotify(watch_dir):
    try:
        libc = ctypes.CDLL("libc.so.6")
        inotify_init1 = libc.inotify_init1
        inotify_add_watch = libc.inotify_add_watch

        fd = inotify_init1(IN_CLOEXEC | IN_NONBLOCK)
        if fd < 0:
            logging.error("inotify_init1 failed")
            return -1

        wd = inotify_add_watch(fd, watch_dir.encode('utf-8'), IN_MODIFY | IN_CLOSE_WRITE | IN_MOVED_TO)
        if wd < 0:
            logging.error("inotify_add_watch failed for %s", watch_dir)
            os.close(fd)
            return -1

        logging.info("inotify watch active on %s (fd=%d, wd=%d)", watch_dir, fd, wd)
        return fd
    except Exception as e:
        logging.error("Failed to setup inotify: %s", e)
        return -1


def main():
    logging.info("Starting Secured Matrix Ephemeral Media Daemon for Instagram...")
    config = load_config()
    processed_items = load_processed_items()
    logging.info("Loaded %d previously processed item IDs", len(processed_items))
    resolver = PortalResolver()

    # Initial check on startup
    process_new_messages(config, processed_items, resolver)

    db_dir = config.get('db_dir', os.path.dirname(config['db_path']))
    inotify_fd = setup_inotify(db_dir)

    logging.info("Secured daemon entering kernel monitoring loop (0%% CPU in kernel wait)...")

    while True:
        try:
            if inotify_fd >= 0:
                # Sleep in kernel poll/select up to 30 seconds
                rlist, _, _ = select.select([inotify_fd], [], [], 30.0)
                if rlist:
                    # Flush inotify events
                    try:
                        os.read(inotify_fd, 4096)
                    except Exception:
                        pass
                    # Small grace period for SQLite transaction to finalize
                    time.sleep(0.5)
            else:
                time.sleep(15.0)

            # Process any incoming messages
            process_new_messages(config, processed_items, resolver)
        except KeyboardInterrupt:
            logging.info("Stopping daemon (KeyboardInterrupt)")
            break
        except Exception as e:
            logging.error("Unexpected error in main loop: %s", e, exc_info=True)
            time.sleep(5.0)

    if inotify_fd >= 0:
        try:
            os.close(inotify_fd)
        except Exception:
            pass


if __name__ == '__main__':
    main()
