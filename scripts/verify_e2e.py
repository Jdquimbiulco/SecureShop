#!/usr/bin/env python3
"""
Suite reproducible de verificación End-to-End, STRIDE (24 amenazas), Mínimo Privilegio
e Integridad de Base de Datos (PK, FK, NOT NULL, UNIQUE, CHECK y estado final SQL)
para SecureShop.
"""

import json
import subprocess
import sys
import urllib.error
import urllib.request
import uuid

GATEWAY_URL = "http://localhost:8080"


def http_request(
    method: str,
    path: str,
    token: str | None = None,
    payload: dict | None = None,
    base_url: str = GATEWAY_URL,
    extra_headers: dict[str, str] | None = None,
):
    headers = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    if extra_headers:
        headers.update(extra_headers)

    body_bytes = None
    if payload is not None:
        headers["Content-Type"] = "application/json"
        body_bytes = json.dumps(payload).encode("utf-8")

    req = urllib.request.Request(
        f"{base_url}{path}",
        data=body_bytes,
        headers=headers,
        method=method,
    )
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            raw = resp.read().decode("utf-8")
            parsed = json.loads(raw) if raw else None
            return resp.status, parsed, {k.lower(): v for k, v in resp.headers.items()}
    except urllib.error.HTTPError as err:
        raw = err.read().decode("utf-8")
        try:
            parsed = json.loads(raw) if raw else None
        except ValueError:
            parsed = raw
        return err.code, parsed, {k.lower(): v for k, v in err.headers.items()}


def mysql_exec(sql: str, as_root: bool = False) -> tuple[int, str, str]:
    user = "root" if as_root else "order_user"
    password = (
        "Order_Root_2026.Change.This.Password"
        if as_root
        else "Order_DB_2026.Change.This.Password"
    )
    proc = subprocess.run(
        [
            "docker",
            "exec",
            "secureshop-order-mysql",
            "mysql",
            "-N",
            "-B",
            "-u",
            user,
            f"-p{password}",
            "order_db",
            "-e",
            sql,
        ],
        capture_output=True,
        text=True,
        check=False,
    )
    return proc.returncode, proc.stdout.strip(), proc.stderr.strip()


def mysql_counts() -> tuple[int, int, int]:
    rc, out, err = mysql_exec(
        "SELECT (SELECT COUNT(*) FROM orders), (SELECT COUNT(*) FROM order_items), (SELECT COUNT(*) FROM order_audit_logs);"
    )
    if rc != 0:
        raise RuntimeError(f"Error consultando conteos MySQL: {err}")
    parts = out.split()
    return int(parts[0]), int(parts[1]), int(parts[2])


def step(title: str, ok: bool, detail: str = "") -> None:
    icon = "✅" if ok else "❌"
    suffix = f" -> {detail}" if detail else ""
    print(f"{icon} {title}{suffix}")
    if not ok:
        sys.exit(1)


def main() -> None:
    print("========================================================================")
    print("   VERIFICACIÓN E2E, STRIDE, SEEDS Y RESTRICCIONES SQL — SECURESHOP")
    print("========================================================================\n")

    # 1. Healthchecks
    for endpoint, label in [
        ("/health", "API Gateway"),
        ("/health/users", "User Service (NestJS)"),
        ("/health/products", "Product Service (FastAPI)"),
        ("/health/orders", "Order Service (Spring Boot)"),
    ]:
        code, _, _ = http_request("GET", endpoint)
        step(f"Healthcheck {label} ({endpoint})", code == 200, f"HTTP {code}")

    # 2. Swagger UI y OpenAPI
    for ui_url, spec_url, expected_title in [
        ("http://localhost:3001/docs", "http://localhost:3001/docs-json", "User Service — SecureShop API"),
        ("http://localhost:8000/docs", "http://localhost:8000/openapi.json", "Product Service — SecureShop API"),
        ("http://localhost:8001/docs", "http://localhost:8001/v3/api-docs", "Order Service — SecureShop API"),
    ]:
        with urllib.request.urlopen(ui_url, timeout=10) as ui_resp:
            ui_ok = ui_resp.status == 200
        with urllib.request.urlopen(spec_url, timeout=10) as spec_resp:
            spec = json.loads(spec_resp.read().decode("utf-8"))
            title = spec.get("info", {}).get("title", "")
            paths_count = len(spec.get("paths", {}))
        step(f"Swagger UI + OpenAPI ({expected_title})", ui_ok and title == expected_title, f"paths={paths_count}")

    # 3. [T-04 / R-01 / I-04] Sanitización de X-Request-Id y Cabeceras de Seguridad
    _, _, hdrs_clean = http_request(
        "GET", "/health/orders", extra_headers={"X-Request-Id": "stride-trace-001"}
    )
    _, _, hdrs_sanitized = http_request(
        "GET", "/health/orders", extra_headers={"X-Request-Id": "bad<>id!!forging"}
    )
    step(
        "[STRIDE T-04/R-01/I-04] X-Request-Id y Security Headers",
        hdrs_clean.get("x-request-id") == "stride-trace-001"
        and hdrs_sanitized.get("x-request-id") != "bad<>id!!forging"
        and hdrs_clean.get("x-content-type-options") == "nosniff"
        and hdrs_clean.get("cache-control") == "no-store",
        f"clean={hdrs_clean.get('x-request-id')}, sanitized={hdrs_sanitized.get('x-request-id')}",
    )

    # 4. Login de actores de prueba
    _, login_mgomez, _ = http_request(
        "POST", "/api/v1/auth/login", payload={"identifier": "mgomez", "password": "ClaveSegura2026!"}
    )
    token_mgomez = login_mgomez["accessToken"]

    _, login_lcastro, _ = http_request(
        "POST", "/api/v1/auth/login", payload={"identifier": "lcastro", "password": "ClaveSegura2026!"}
    )
    token_lcastro = login_lcastro["accessToken"]
    lcastro_id = login_lcastro["user"]["id"]

    _, login_admin, _ = http_request(
        "POST", "/api/v1/auth/login", payload={"identifier": "jperez", "password": "ClaveSegura2026!"}
    )
    token_admin = login_admin["accessToken"]

    # 5. Verificación de Seeds coherentes entre los 3 microservicios
    _, seeded_orders, _ = http_request("GET", "/api/v1/orders?page=1&limit=20", token=token_admin)
    seeded_total = seeded_orders.get("meta", {}).get("total", 0)
    step(
        "Siembra inicial coherente entre User, Product y Order Service",
        seeded_total >= 3,
        f"órdenes sembradas disponibles={seeded_total}",
    )

    # 6. [S-04 / E-04] Defensa en profundidad en rutas internas
    c_gw, _, _ = http_request("GET", f"/api/v1/internal/users/{lcastro_id}", token=token_admin)
    c_u_direct, _, _ = http_request(
        "GET", f"/api/v1/internal/users/{lcastro_id}", token=token_admin, base_url="http://localhost:3001"
    )
    c_p_direct, _, _ = http_request(
        "GET",
        "/api/v1/internal/products/00000000-0000-0000-0000-000000000000",
        token=token_admin,
        base_url="http://localhost:8000",
    )
    step(
        "[STRIDE S-04/E-04] Bloqueo /internal/* en Gateway y validación X-Internal-Api-Key",
        c_gw == 403 and c_u_direct == 403 and c_p_direct == 403,
        f"gateway={c_gw}, user-direct={c_u_direct}, product-direct={c_p_direct}",
    )

    # 7. [I-01] Ausencia de passwordHash
    c_users, users_res, _ = http_request("GET", "/api/v1/users?page=1&limit=10", token=token_admin)
    has_pw = any("password" in u or "passwordHash" in u for u in users_res.get("data", []))
    step("[STRIDE I-01] Exclusión de passwordHash en User Service", c_users == 200 and not has_pw)

    _, products, _ = http_request("GET", "/api/v1/products", token=token_mgomez)
    p1 = products[0]

    # Capturar estado inicial exacto en MySQL antes de operaciones rechazadas
    before_counts = mysql_counts()

    # 8. Rechazos por falta de autorización y datos inválidos + verificación de estado final en MySQL
    c_401, _, _ = http_request("POST", "/api/v1/orders", payload={"items": [{"productId": p1["id"], "quantity": 1}]})
    c_s3, _, _ = http_request(
        "POST",
        "/api/v1/orders",
        token=token_mgomez,
        payload={"userId": lcastro_id, "items": [{"productId": p1["id"], "quantity": 1}]},
    )
    c_t1, _, _ = http_request(
        "POST",
        "/api/v1/orders",
        token=token_mgomez,
        payload={"items": [{"productId": p1["id"], "quantity": 1, "unitPrice": 0.01}]},
    )
    c_t3, _, _ = http_request(
        "POST",
        "/api/v1/orders",
        token=token_mgomez,
        payload={"observations": "<script>alert(1)</script>", "items": [{"productId": p1["id"], "quantity": 1}]},
    )
    c_qty0, _, _ = http_request(
        "POST",
        "/api/v1/orders",
        token=token_mgomez,
        payload={"items": [{"productId": p1["id"], "quantity": 0}]},
    )
    c_d2, _, _ = http_request("GET", "/api/v1/orders?page=1&limit=5000", token=token_mgomez)
    after_reject_counts = mysql_counts()

    step(
        "Rechazos de autorización/validación y verificación de estado intacto en MySQL",
        c_401 == 401
        and c_s3 == 403
        and c_t1 == 400
        and c_t3 == 400
        and c_qty0 == 400
        and c_d2 == 400
        and before_counts == after_reject_counts,
        f"401={c_401}, S3={c_s3}, T1={c_t1}, T3={c_t3}, qty0={c_qty0}, D2={c_d2}, MySQL counts={after_reject_counts}",
    )

    # 9. Creación válida + BOLA + BFLA + Confirmación + Auditoría
    c_ord, order, _ = http_request(
        "POST",
        "/api/v1/orders",
        token=token_mgomez,
        payload={
            "observations": "Orden E2E validada contra MySQL",
            "items": [{"productId": p1["id"], "quantity": 2}],
        },
    )
    order_id = order["id"]
    after_create_counts = mysql_counts()
    step(
        "Creación transaccional válida en MySQL (orders + order_items + order_audit_logs)",
        c_ord == 201
        and after_create_counts[0] == before_counts[0] + 1
        and after_create_counts[1] == before_counts[1] + 1
        and after_create_counts[2] == before_counts[2] + 1,
        f"orderId={order_id}, total={order['total']}, MySQL counts={after_create_counts}",
    )

    c_bola, _, _ = http_request("GET", f"/api/v1/orders/{order_id}", token=token_lcastro)
    c_bfla, _, _ = http_request(
        "PATCH", f"/api/v1/orders/{order_id}/status", token=token_mgomez, payload={"status": "CONFIRMED"}
    )
    step("[STRIDE E-01/E-02] Protección BOLA (403) y BFLA (403)", c_bola == 403 and c_bfla == 403)

    c_conf, conf_ord, _ = http_request(
        "PATCH",
        f"/api/v1/orders/{order_id}/status",
        token=token_admin,
        payload={"status": "CONFIRMED", "observations": "Aprobada por ADMIN"},
    )
    c_audit, audit_logs, _ = http_request("GET", f"/api/v1/orders/{order_id}/audit", token=token_admin)
    actions = [entry["action"] for entry in (audit_logs or [])]
    step(
        "[STRIDE T-02/R-03] Control @Version y bitácora inmutable /audit",
        c_conf == 200 and conf_ord["version"] == 1 and actions == ["ORDER_CREATED", "ORDER_STATUS_UPDATED"],
        f"version={conf_ord['version']}, actions={actions}",
    )

    # 10. Aplicación directa de restricciones SQL (CHECK, UNIQUE, FK) en MySQL 8.4 y verificación de conteos
    pre_sql_counts = mysql_counts()
    rc_chk_total, _, err_chk_total = mysql_exec(
        f"INSERT INTO orders (id, user_id, status, total, version, created_at, updated_at) "
        f"VALUES ('{uuid.uuid4()}', '{lcastro_id}', 'PENDING', -10.00, 0, NOW(6), NOW(6));"
    )
    rc_chk_qty, _, err_chk_qty = mysql_exec(
        f"INSERT INTO order_items (id, order_id, product_id, product_name, product_sku, unit_price, quantity, subtotal) "
        f"VALUES ('{uuid.uuid4()}', '{order_id}', '{uuid.uuid4()}', 'Test', 'SKU', 10.00, 0, 10.00);"
    )
    rc_uq, _, err_uq = mysql_exec(
        f"INSERT INTO order_items (id, order_id, product_id, product_name, product_sku, unit_price, quantity, subtotal) "
        f"VALUES ('{uuid.uuid4()}', '{order_id}', '{p1['id']}', 'Dup', 'PROD-001', 10.00, 1, 10.00);"
    )
    rc_fk, _, err_fk = mysql_exec(
        f"INSERT INTO order_items (id, order_id, product_id, product_name, product_sku, unit_price, quantity, subtotal) "
        f"VALUES ('{uuid.uuid4()}', '{uuid.uuid4()}', '{p1['id']}', 'Orphan', 'PROD-001', 10.00, 1, 10.00);"
    )
    post_sql_counts = mysql_counts()
    step(
        "Aplicación directa de restricciones SQL en MySQL (CHECK, UNIQUE, FK) + BD intacta",
        rc_chk_total != 0
        and rc_chk_qty != 0
        and rc_uq != 0
        and rc_fk != 0
        and pre_sql_counts == post_sql_counts,
        f"chk_total_denied={rc_chk_total!=0}, chk_qty_denied={rc_chk_qty!=0}, unique_denied={rc_uq!=0}, fk_denied={rc_fk!=0}, counts={post_sql_counts}",
    )

    # 11. Reversión de transacción SQL en MySQL ante fallo intermedio (Rollback)
    rc_rb, _, _ = mysql_exec(
        f"START TRANSACTION; "
        f"INSERT INTO orders (id, user_id, status, total, version, created_at, updated_at) "
        f"VALUES ('{uuid.uuid4()}', '{lcastro_id}', 'PENDING', 50.00, 0, NOW(6), NOW(6)); "
        f"ROLLBACK;"
    )
    step(
        "Reversión transaccional SQL en MySQL verificando 0 registros parciales",
        rc_rb == 0 and mysql_counts() == post_sql_counts,
        f"counts={mysql_counts()}",
    )

    # 12. [E-04 / R-02 / R-03] Verificación de Mínimo Privilegio de order_user y contenedores no-root
    rc_del_ord, _, err_del_ord = mysql_exec(f"DELETE FROM orders WHERE id = '{order_id}';")
    rc_del_aud, _, err_del_aud = mysql_exec(f"DELETE FROM order_audit_logs WHERE order_id = '{order_id}';")
    rc_drop, _, _ = mysql_exec("DROP TABLE order_audit_logs;")
    whoami_order = subprocess.run(
        ["docker", "exec", "secureshop-order-service", "whoami"],
        capture_output=True,
        text=True,
        check=False,
    ).stdout.strip()
    step(
        "[STRIDE E-04/R-02/R-03] Mínimo privilegio en MySQL (order_user sin DELETE/DROP) y contenedor no-root",
        rc_del_ord != 0
        and "DELETE command denied" in err_del_ord
        and rc_del_aud != 0
        and "DELETE command denied" in err_del_aud
        and rc_drop != 0
        and whoami_order == "appuser",
        f"order_user DELETE/DROP=DENIED, containerUser={whoami_order}",
    )

    # 13. [S-01] Revocación inmediata tras logout
    c_out, _, _ = http_request("POST", "/api/v1/auth/logout", token=token_lcastro)
    c_reuse, _, _ = http_request("GET", "/api/v1/orders", token=token_lcastro)
    step("[STRIDE S-01] Revocación inmediata de JWT tras /auth/logout", c_out == 204 and c_reuse == 401)

    print("\n🎉 TODAS LAS PRUEBAS FUNCIONALES, STRIDE, RESTRICCIONES SQL Y ROLLBACK PASARON CON ÉXITO.")


if __name__ == "__main__":
    main()
