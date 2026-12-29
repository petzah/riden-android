#!/usr/bin/env python3
"""HTTPS in front of the simulated dongle, which only speaks HTTP: for EndToEndTest over an encrypted connection.

  tools/tls_proxy.py 127.0.0.1:18080 18443 a 18444 b

listens on port 18443 with the test certificate a.pem and on 18444 with b.pem (app/src/test/resources): the same
dongle before and after a factory reset.
"""

import asyncio
from pathlib import Path
import ssl
import sys

CERTIFICATES = Path(__file__).resolve().parent.parent / "app/src/test/resources"


async def copy(reader, writer):
    try:
        while data := await reader.read(65536):
            writer.write(data)
            await writer.drain()
    except (OSError, ssl.SSLError):
        pass
    finally:
        writer.close()


async def main():
    host, port = sys.argv[1].rsplit(":", 1)

    async def connected(reader, writer):
        try:
            # Only once the request is here: the simulated dongle hangs up when it has to wait for it.
            first = await reader.read(65536)
            to_reader, to_writer = await asyncio.open_connection(host, int(port))
        except OSError:
            writer.close()
            return
        to_writer.write(first)
        await asyncio.gather(copy(reader, to_writer), copy(to_reader, writer))

    servers = []
    for listen, name in zip(sys.argv[2::2], sys.argv[3::2]):
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.load_cert_chain(CERTIFICATES / f"{name}.pem", CERTIFICATES / f"{name}.key")
        servers.append(await asyncio.start_server(connected, "127.0.0.1", int(listen), ssl=context))
    await asyncio.gather(*(s.serve_forever() for s in servers))


if __name__ == "__main__":
    asyncio.run(main())
