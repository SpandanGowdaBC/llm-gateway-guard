"""Generate a short-lived HS256 token for the local gateway. Python standard library only."""
import base64
import hashlib
import hmac
import json
import os
import sys
import time

def encode(value):
    return base64.urlsafe_b64encode(value).rstrip(b"=")

def create(tenant, secret):
    now = int(time.time())
    header = encode(b'{"alg":"HS256","typ":"JWT"}')
    payload = encode(json.dumps({"tenant_id": tenant, "iat": now, "exp": now + 3600}).encode())
    body = header + b"." + payload
    signature = encode(hmac.new(secret.encode(), body, hashlib.sha256).digest())
    return (body + b"." + signature).decode()

if __name__ == "__main__":
    demo_secret = "local-dev-secret-key-that-is-at-least-32-bytes-long!"
    print(create(sys.argv[1] if len(sys.argv) > 1 else "demo", os.getenv("JWT_SECRET", demo_secret)))
