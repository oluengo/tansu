"""Relé Nostr mínimo para la prueba de pantallas (NIP-01): REQ con filtros, EVENT (lo guarda y dice OK), CLOSE.
Uso: python3 relay.py seed.json 7777 7778   (websockets==12)"""
import asyncio, json, sys
from http import HTTPStatus
import websockets

seed = json.load(open(sys.argv[1]))
store = {p: list(seed.get(p, [])) for p in sys.argv[2:]}


def match(e, f):
    if "ids" in f and e["id"] not in f["ids"]: return False
    if "authors" in f and e["pubkey"] not in f["authors"]: return False
    if "kinds" in f and e["kind"] not in f["kinds"]: return False
    if "since" in f and e["created_at"] < f["since"]: return False
    if "until" in f and e["created_at"] > f["until"]: return False
    for k, v in f.items():
        if k.startswith("#") and not any(t and t[0] == k[1:] and len(t) > 1 and t[1] in v for t in e["tags"]): return False
    return True


def serve(port):
    async def handler(ws, path=None):
        try:
            await loop(ws)
        except websockets.ConnectionClosed:
            pass

    async def loop(ws):
        async for msg in ws:
            try: m = json.loads(msg)
            except Exception: continue
            if m[0] == "REQ":
                sid, out = m[1], []
                for f in m[2:]:
                    hits = sorted((e for e in store[port] if match(e, f)), key=lambda e: -e["created_at"])
                    out += hits[: f.get("limit", 10_000)]
                seen = set()
                for e in out:
                    if e["id"] in seen: continue
                    seen.add(e["id"]); await ws.send(json.dumps(["EVENT", sid, e]))
                await ws.send(json.dumps(["EOSE", sid]))
            elif m[0] == "EVENT":
                store[port].append(m[1]); await ws.send(json.dumps(["OK", m[1]["id"], True, ""]))

    async def info(path, headers):
        if "nostr+json" in headers.get("Accept", ""):
            body = json.dumps({"name": f"Relé de prueba {port}", "description": "Solo para la prueba de pantallas", "supported_nips": [1, 9, 11]})
            return HTTPStatus.OK, [("Content-Type", "application/nostr+json"), ("Access-Control-Allow-Origin", "*")], body.encode()
        return None

    return websockets.serve(handler, "0.0.0.0", int(port), process_request=info)


async def main():
    await asyncio.gather(*(serve(p) for p in store))
    print("relés:", ", ".join(store), flush=True)
    await asyncio.Future()

asyncio.run(main())
