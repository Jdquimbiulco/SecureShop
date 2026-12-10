#!/usr/bin/env python3
"""
Script manual e idempotente de siembra (seed) para Order Service.
Consulta usuarios y productos reales a través del API Gateway (:8080) y registra
órdenes de demostración coherentes entre User Service, Product Service y Order Service.
"""

import json
import os
import urllib.request

GATEWAY_URL = os.environ.get("GATEWAY_URL", "http://localhost:8080")
DEMO_PASSWORD = os.environ.get("SEED_DEMO_PASSWORD", "ClaveSegura2026!")


def api_call(method: str, path: str, token: str | None = None, body: dict | None = None):
    headers = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode("utf-8")

    req = urllib.request.Request(f"{GATEWAY_URL}{path}", data=data, headers=headers, method=method)
    with urllib.request.urlopen(req, timeout=10) as resp:
        raw = resp.read().decode("utf-8")
        return resp.status, json.loads(raw) if raw else None


def login(username: str) -> str:
    _, data = api_call(
        "POST",
        "/api/v1/auth/login",
        body={"identifier": username, "password": DEMO_PASSWORD},
    )
    return data["accessToken"]


def main() -> None:
    print("🌱 Verificando siembra de órdenes en Order Service...")
    admin_token = login("jperez")
    _, existing = api_call("GET", "/api/v1/orders?page=1&limit=5", token=admin_token)
    total = existing.get("meta", {}).get("total", 0)
    if total > 0:
        print(f"ℹ️ Ya existen {total} órdenes registradas en MySQL. Siembra idempotente omitida.")
        return

    mgomez_token = login("mgomez")
    lcastro_token = login("lcastro")

    _, products = api_call("GET", "/api/v1/products?page=1&limit=20", token=mgomez_token)
    by_sku = {p["sku"]: p["id"] for p in products}

    p1 = by_sku.get("PROD-001", products[0]["id"])
    p2 = by_sku.get("PROD-002", products[1]["id"])
    p3 = by_sku.get("PROD-003", products[2]["id"])

    _, o1 = api_call(
        "POST",
        "/api/v1/orders",
        token=mgomez_token,
        body={
            "observations": "Orden seed #1: Laptop + Mouse (PENDING)",
            "items": [{"productId": p1, "quantity": 1}, {"productId": p2, "quantity": 2}],
        },
    )
    print(f"   ✅ Orden 1 creada (PENDING): {o1['id']} - Total ${o1['total']}")

    _, o2 = api_call(
        "POST",
        "/api/v1/orders",
        token=mgomez_token,
        body={
            "observations": "Orden seed #2: Teclado Mecánico",
            "items": [{"productId": p3, "quantity": 1}],
        },
    )
    api_call(
        "PATCH",
        f"/api/v1/orders/{o2['id']}/status",
        token=admin_token,
        body={"status": "CONFIRMED", "observations": "Confirmada en seed inicial"},
    )
    print(f"   ✅ Orden 2 creada y confirmada (CONFIRMED): {o2['id']}")

    _, o3 = api_call(
        "POST",
        "/api/v1/orders",
        token=lcastro_token,
        body={
            "observations": "Orden seed #3: Mouse para segundo cliente",
            "items": [{"productId": p2, "quantity": 1}],
        },
    )
    api_call(
        "PATCH",
        f"/api/v1/orders/{o3['id']}/status",
        token=admin_token,
        body={"status": "CONFIRMED"},
    )
    api_call(
        "PATCH",
        f"/api/v1/orders/{o3['id']}/status",
        token=admin_token,
        body={"status": "COMPLETED", "observations": "Completada en seed inicial"},
    )
    print(f"   ✅ Orden 3 creada y completada (COMPLETED): {o3['id']}")
    print("✅ Siembra de Order Service finalizada correctamente.")


if __name__ == "__main__":
    main()
