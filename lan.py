"""IPv4 Just Drop it discovery. See LanDiscovery.kt for the Android peer."""

import ipaddress
import json
import re
import socket
import threading
import time

import psutil


DISCOVERY_PORT = 53318
GROUP = "239.255.83.18"
INTERVAL = 2
EXPIRY = 10


def local_interfaces():
    """Keep all active LANs, including an offline Wi-Fi or hosted hotspot."""
    stats = psutil.net_if_stats()
    ranked = []
    for name, addresses in psutil.net_if_addrs().items():
        if name in stats and not stats[name].isup:
            continue
        for addr in addresses:
            if addr.family != socket.AF_INET or not addr.netmask:
                continue
            try:
                iface = ipaddress.IPv4Interface(f"{addr.address}/{addr.netmask}")
            except ValueError:
                continue
            ip = iface.ip
            if ip.is_loopback or ip.is_unspecified or not 1 <= iface.network.prefixlen <= 30:
                continue
            # Prefer the address a phone can reach when several adapters are up.
            wifi = re.search(r"wi-?fi|wlan|^wl|hotspot|local area connection\*", name, re.I)
            virtual = re.search(r"virtual|vmware|veth|docker|vpn|^tun|^tap|vbox|wsl|^br-", name, re.I)
            hotspot = str(ip) == "192.168.137.1"
            ranked.append(((ip.is_link_local, bool(virtual), not hotspot, not wifi, not ip.is_private), iface))
    return tuple(dict.fromkeys(i for _, i in sorted(ranked, key=lambda pair: pair[0])))


def parse_peer(data, source, own_id, interfaces):
    """Use the datagram's on-link sender, never an address in its JSON."""
    try:
        ip = ipaddress.IPv4Address(source)
        if ip.is_multicast or ip.is_unspecified or not any(ip in i.network for i in interfaces):
            return None
        msg = json.loads(data.decode("utf-8"))
    except (ValueError, RecursionError):
        return None
    if not isinstance(msg, dict) or msg.get("app") != "pcdrop":
        return None
    peer_id, port = msg.get("id"), msg.get("port", 8000)
    kind = msg.get("type", "pc")  # PC Drop 1.2.1 did not send a type.
    if (not isinstance(peer_id, str) or not re.fullmatch(r"[\w-]{1,64}", peer_id)
            or peer_id == own_id or kind not in ("pc", "android")
            or not isinstance(port, int) or not 8000 <= port < 8020):
        return None
    name = msg.get("name")
    if not isinstance(name, str) or not name.isprintable() or not name.strip():
        name = source
    return ({"id": peer_id, "type": kind, "name": name.strip()[:64], "ip": source,
             "port": port}, msg.get("query") is True)


class Discovery:
    def __init__(self, identity):
        self.own_id = identity["id"]
        self.hello = json.dumps(dict(identity, query=True)).encode()
        self.reply = json.dumps(identity).encode()
        self._lock = threading.Lock()
        self._peers = {}
        self._stop = threading.Event()
        self.error = None

    def devices(self):
        with self._lock:
            return [dict(info) for info, _ in self._peers.values()]

    def start(self):
        threading.Thread(target=self._run, daemon=True, name="Just Drop it discovery").start()

    def stop(self):
        self._stop.set()

    def _run(self):
        while not self._stop.is_set():
            try:
                with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
                    sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
                    sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
                    sock.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_TTL, 1)
                    sock.bind(("", DISCOVERY_PORT))
                    sock.settimeout(0.5)
                    self.error = None
                    self._listen(sock, local_interfaces())
            except OSError as exc:
                self.error = str(exc)
                self._stop.wait(INTERVAL)
            with self._lock:
                self._peers.clear()

    def _listen(self, sock, interfaces):
        for iface in interfaces:
            try:
                membership = socket.inet_aton(GROUP) + iface.ip.packed
                sock.setsockopt(socket.IPPROTO_IP, socket.IP_ADD_MEMBERSHIP, membership)
            except OSError:
                pass  # Directed broadcast still works without multicast.
        next_hello = 0
        while not self._stop.is_set():
            now = time.monotonic()
            if now >= next_hello:
                if local_interfaces() != interfaces:
                    return  # Rejoin multicast on the new adapters.
                with self._lock:
                    self._peers = {key: p for key, p in self._peers.items() if now - p[1] < EXPIRY}
                for iface in interfaces:
                    try:
                        sock.sendto(self.hello, (str(iface.network.broadcast_address), DISCOVERY_PORT))
                    except OSError:
                        pass
                    try:
                        sock.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_IF, iface.ip.packed)
                        sock.sendto(self.hello, (GROUP, DISCOVERY_PORT))
                    except OSError:
                        pass
                next_hello = now + INTERVAL
            try:
                data, (source, _) = sock.recvfrom(2048)
            except (socket.timeout, ConnectionResetError):
                continue
            parsed = parse_peer(data, source, self.own_id, interfaces)
            if parsed:
                info, query = parsed
                with self._lock:
                    self._peers[info["id"]] = (info, time.monotonic())
                if query:
                    try:
                        sock.sendto(self.reply, (source, DISCOVERY_PORT))
                    except OSError:
                        pass
