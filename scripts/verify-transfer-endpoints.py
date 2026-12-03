#!/usr/bin/env python3
"""Comprueba si un destino Minecraft acepta el handshake Transfer (intention=3).

No completa la autenticación ni entra al servidor. Puede dejar una línea CodexProbe
en el log de conexiones del destino.
"""

from __future__ import annotations

import argparse
import json
import socket
import struct
import uuid


PROTOCOL_1_21_4 = 769


def encode_varint(value: int) -> bytes:
    result = bytearray()
    while True:
        current = value & 0x7F
        value >>= 7
        result.append(current | (0x80 if value else 0))
        if not value:
            return bytes(result)


def read_varint(connection: socket.socket) -> int:
    value = 0
    for index in range(5):
        raw = connection.recv(1)
        if not raw:
            raise EOFError("el destino cerró la conexión")
        value |= (raw[0] & 0x7F) << (7 * index)
        if not raw[0] & 0x80:
            return value
    raise ValueError("VarInt inválido")


def decode_disconnect(payload: bytes) -> object:
    index = 0
    size = 0
    shift = 0
    while True:
        current = payload[index]
        index += 1
        size |= (current & 0x7F) << shift
        if not current & 0x80:
            break
        shift += 7
    return json.loads(payload[index:index + size])


def probe(host: str, port: int, timeout: float) -> dict[str, object]:
    with socket.create_connection((host, port), timeout) as connection:
        connection.settimeout(timeout)
        encoded_host = host.encode("utf-8")
        handshake = (
            encode_varint(PROTOCOL_1_21_4)
            + encode_varint(len(encoded_host))
            + encoded_host
            + struct.pack(">H", port)
            + encode_varint(3)
        )
        connection.sendall(encode_varint(len(handshake) + 1) + b"\x00" + handshake)

        username = b"CodexProbe"
        login_start = encode_varint(len(username)) + username + uuid.uuid4().bytes
        connection.sendall(encode_varint(len(login_start) + 1) + b"\x00" + login_start)

        packet_length = read_varint(connection)
        packet_id = read_varint(connection)
        remaining = packet_length - len(encode_varint(packet_id))
        payload = bytearray()
        while len(payload) < remaining:
            chunk = connection.recv(remaining - len(payload))
            if not chunk:
                raise EOFError("respuesta incompleta")
            payload.extend(chunk)

        result: dict[str, object] = {
            "host": host,
            "port": port,
            "transfer_enabled": packet_id != 0,
        }
        if packet_id == 0:
            result["disconnect"] = decode_disconnect(bytes(payload))
        else:
            result["response"] = "handshake Transfer aceptado; comenzó el login"
        return result


def endpoint(value: str) -> tuple[str, int]:
    host, separator, raw_port = value.rpartition(":")
    if not separator or not host:
        raise argparse.ArgumentTypeError("usa host:puerto")
    port = int(raw_port)
    if not 1 <= port <= 65535:
        raise argparse.ArgumentTypeError("puerto fuera de rango")
    return host, port


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "endpoints",
        nargs="*",
        type=endpoint,
        default=[("31.211.189.107", 25510), ("mc.abysscraft.live", 25565)],
    )
    parser.add_argument("--timeout", type=float, default=5.0)
    args = parser.parse_args()

    success = True
    for host, port in args.endpoints:
        try:
            result = probe(host, port, args.timeout)
            success &= bool(result["transfer_enabled"])
        except Exception as error:  # diagnóstico CLI: se imprime la causa exacta
            result = {"host": host, "port": port, "transfer_enabled": False,
                      "error": f"{type(error).__name__}: {error}"}
            success = False
        print(json.dumps(result, ensure_ascii=False))
    return 0 if success else 1


if __name__ == "__main__":
    raise SystemExit(main())
