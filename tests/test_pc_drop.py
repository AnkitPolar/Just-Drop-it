"""Run with python -m unittest discover -s tests."""
import http.client
import ipaddress
import json
from pathlib import Path
import runpy
import socket
import tempfile
import threading
import time
import unittest
from unittest.mock import patch
import urllib.parse

import lan


def load_pc(dest):
    with patch("os.path.expanduser", return_value=str(dest)):
        app = runpy.run_path(str(Path(__file__).parents[1] / "PC_Drop.pyw"))
    state = app["start_http_server"].__globals__
    state["send_pc_notification"] = lambda *_: None
    state["UPLOAD_DIR"] = str(dest)
    return state


class DiscoveryTests(unittest.TestCase):
    def test_subnet_and_validation(self):
        interfaces = (ipaddress.ip_interface("192.168.2.1/23"),)
        def parse(payload, ip="192.168.3.17"):
            return lan.parse_peer(json.dumps(payload).encode(), ip, "self", interfaces)
        pc = dict(app="pcdrop", id="pc-1", name="Linux", port=8019)
        self.assertEqual(parse(pc)[0]["type"], "pc")
        phone, query = parse(dict(pc, type="android", query=True, ip="10.0.0.5"))
        self.assertEqual((phone["ip"], phone["type"], phone["port"], query),
                         ("192.168.3.17", "android", 8019, True))
        self.assertIsNone(parse(pc, "192.168.4.17"))
        for bad in [[], {}, dict(pc, id="self"), dict(pc, port=9000), dict(pc, type="web")]:
            self.assertIsNone(parse(bad))

    def test_datagrams_and_expiry(self):
        # Use an isolated loopback port. No announcements leave this computer.
        iface = ipaddress.ip_interface("127.0.0.1/32")
        service = lan.Discovery(dict(app="pcdrop", id="self", port=8000))
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as udp, \
                socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as other:
            other.bind(("127.0.0.1", 0))
            other.settimeout(2)
            udp.bind(("127.0.0.1", 0))
            udp.settimeout(0.05)
            with patch.multiple(lan, local_interfaces=lambda: (iface,), INTERVAL=0.1,
                                EXPIRY=0.35, DISCOVERY_PORT=other.getsockname()[1], GROUP="127.0.0.1"):
                thread = threading.Thread(target=service._listen, args=(udp, (iface,)), daemon=True)
                thread.start()
                try:
                    other.sendto(b'not json', udp.getsockname())
                    hello = dict(app="pcdrop", id="a", type="android", port=8001, query=True)
                    for _ in range(2):
                        other.sendto(json.dumps(hello).encode(), udp.getsockname())
                    deadline = time.monotonic() + 2
                    while time.monotonic() < deadline:
                        if not json.loads(other.recv(2048)).get("query"):
                            break
                    else:
                        self.fail("No unicast reply")
                    self.assertEqual([d["id"] for d in service.devices()], ["a"])
                    while service.devices() and time.monotonic() < deadline:
                        time.sleep(0.03)
                    self.assertEqual(service.devices(), [])
                finally:
                    service.stop()
                    thread.join(2)


class DesktopTransferTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.src = Path(temp.name) / "src"
        self.dest = Path(temp.name) / "dest"
        self.src.mkdir()
        self.dest.mkdir()
        self.sender = load_pc(self.src)
        self.receiver = load_pc(self.dest)
        self.receiver["approval_prompt_callback"] = self.approve
        server = self.receiver["HighSpeedHTTPServer"](("127.0.0.1", 0), self.receiver["FileTransferHandler"])
        server.start_secure()
        self.sender["pair_prompt"] = lambda _, code: code == server.code
        self.addCleanup(server.server_close)
        self.addCleanup(server.shutdown)
        threading.Thread(target=server.serve_forever, args=(0.05,), daemon=True).start()
        self.port = server.server_port

    def approve(self, sid, *_):
        self.receiver["transfer_sessions"][sid]["status"] = "approved"

    def send(self, path):
        results = []
        self.sender["send_files_to_peer_thread"]("127.0.0.1", self.port, "PC", [str(path)],
                                                lambda ok, msg: results.append((ok, msg)))
        self.assertEqual(len(results), 1, results)
        return results[0]

    def test_transfer_folder_and_browse(self):
        folder = self.src / "shared"
        folder.mkdir()
        data = b"abcd" * (4 * 1024 * 1024 + 50)
        (folder / "file + 50%.bin").write_bytes(data)
        (folder / "empty").touch()
        ok, msg = self.send(folder)
        self.assertTrue(ok, msg)
        output = self.dest / "shared"
        self.assertEqual((output / "file + 50%.bin").read_bytes(), data)
        self.assertEqual((output / "empty").read_bytes(), b"")
        self.assertFalse(list(self.dest.rglob("*.part")))
        client = http.client.HTTPConnection("127.0.0.1", self.port, timeout=5)
        self.addCleanup(client.close)
        client.request("GET", "/api/browse?" + urllib.parse.urlencode({"path": str(output)}))
        blocked = client.getresponse()
        self.assertEqual(blocked.status, 403)
        blocked.read()
        self.receiver["ALLOW_BROWSE"] = True
        client.request("GET", "/api/browse?" + urllib.parse.urlencode({"path": str(output)}))
        files = json.loads(client.getresponse().read())["entries"]
        self.assertEqual({x["name"] for x in files}, {"file + 50%.bin", "empty"})

    def test_same_name_and_size_still_transfers_new_data(self):
        path = self.src / "version.txt"
        path.write_text("new")
        (self.dest / path.name).write_text("old")
        ok, msg = self.send(path)
        self.assertTrue(ok, msg)
        self.assertEqual((self.dest / path.name).read_text(), "new")

    def test_skip_one_file_does_not_cancel_the_next(self):
        def approve_some(sid, *args):
            self.approve(sid, *args)
            self.receiver["cancel_incoming_single_file"](sid, "first.bin")
        self.receiver["approval_prompt_callback"] = approve_some
        files = [self.src / name for name in ("first.bin", "second.bin")]
        for file in files:
            file.write_bytes(b"x" * 1048576)
        result = []
        self.sender["send_files_to_peer_thread"]("127.0.0.1", self.port, "PC", list(map(str, files)),
                                                lambda ok, msg: result.append((ok, msg)))
        self.assertTrue(result[0][0], result)
        self.assertEqual([p.name for p in self.dest.iterdir()], ["second.bin"])

    def test_cancel_queued_file_keeps_the_rest(self):
        class Feed:
            def start(self, key, title, files, stop, cancel):
                cancel("0")

            def update(self, *args):
                pass
        self.sender["transfer_feed"] = Feed()
        files = [self.src / name for name in ("cancel.bin", "keep.bin")]
        for f in files:
            f.write_bytes(b"data")
        self.sender["send_files_to_peer_thread"]("127.0.0.1", self.port, "PC", list(map(str, files)))
        self.assertEqual([p.name for p in self.dest.iterdir()], ["keep.bin"])

    def test_pause_and_replay_interrupted_chunk(self):
        path = self.src / "recover.bin"
        path.write_bytes(b"packet" * 400000)
        ready = threading.Event()
        paused = []
        attempts = []
        class Feed:
            def start(self, key, title, files, stop, cancel):
                paused.append(stop.paused)
                stop.paused.set()

            def update(self, key, title, *args):
                if title.startswith("Waiting"):
                    ready.set()
        handler = self.receiver["FileTransferHandler"]
        process = handler.do_POST

        def disconnect_once(request):
            if request.path.startswith("/upload_chunk?"):
                attempts.append(request.path)
                if len(attempts) == 1:
                    request.rfile.read(1024)
                    request.close_connection = True
                    return
            process(request)
        handler.do_POST = disconnect_once
        self.sender["transfer_feed"] = Feed()
        result = []
        worker = threading.Thread(target=lambda: result.append(self.send(path)), daemon=True)
        worker.start()
        self.assertTrue(ready.wait(5))
        time.sleep(.4)
        self.assertFalse(attempts)
        paused[0].clear()
        worker.join(15)
        self.assertTrue(result and result[0][0], result)
        self.assertEqual(len(attempts), 2)
        self.assertEqual((self.dest / path.name).read_bytes(), path.read_bytes())

    def test_pairing_declined_sends_no_offer(self):
        self.sender["pair_prompt"] = lambda *_: False
        path = self.src / "private.txt"
        path.write_text("private")
        self.assertFalse(self.send(path)[0])
        self.assertFalse(self.receiver["transfer_sessions"])

    def test_rejected_transfer(self):
        def decline(sid, *_):
            self.receiver["transfer_sessions"][sid]["status"] = "rejected"
        self.receiver["approval_prompt_callback"] = decline
        path = self.src / "no.txt"
        path.write_text("no")
        self.assertFalse(self.send(path)[0])
        self.assertFalse((self.dest / path.name).exists())

    def test_two_browser_phones_can_find_and_relay(self):
        def call(method, path, body=None):
            conn = http.client.HTTPConnection("127.0.0.1", self.port, timeout=4)
            try:
                conn.request(method, path, body, headers={"User-Agent": "iPhone"})
                response = conn.getresponse()
                data = response.read()
                self.assertEqual(response.status, 200, data)
                return data
            finally:
                conn.close()

        for name in ["one", "two"]:
            call("POST", "/api/client/register", json.dumps({"client_id": name}))
        devices = json.loads(call("GET", "/api/devices?exclude=one"))["devices"]
        self.assertEqual([d["id"] for d in devices], ["two"])
        for content in (b"phone to phone", b""):
            manifest = {"target_client_id": "two", "total_bytes": len(content),
                        "files": [{"id": "0", "name": "test.txt", "size": len(content)}]}
            offer = json.loads(call("POST", "/api/relay/offer", json.dumps(manifest)))["offer_id"]
            event = json.loads(call("GET", "/api/client/poll?client_id=two"))["events"][0]
            self.assertEqual(event["offer_id"], offer)
            call("POST", f"/api/relay/respond?offer_id={offer}&action=accepted")
            query = f"?offer_id={offer}&file_id=0"
            dest = http.client.HTTPConnection("127.0.0.1", self.port, timeout=4)
            try:
                dest.request("GET", "/api/relay/download" + query)
                response = dest.getresponse()
                self.assertEqual(call("POST", "/api/relay/upload_chunk" + query, content), b"OK")
                self.assertEqual(response.read(), content)
                call("POST", "/api/relay/finalize" + query)
            finally:
                dest.close()


if __name__ == "__main__":
    unittest.main()
