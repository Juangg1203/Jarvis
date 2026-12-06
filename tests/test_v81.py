"""Pruebas de la v8.1: Jarvis completo en el celular y acceso fuera de casa con Tailscale."""
import json
import subprocess
import urllib.error
import urllib.request

import pytest

from jarvis import celular, config, remoto


@pytest.fixture
def servidor(monkeypatch):
    monkeypatch.setattr(config, "PUERTO_CELULAR", 18766)
    detenidos = []
    srv = celular.Servidor(lambda t: {"respuesta": "hecho", "acciones": [{"id": 1, "herramienta": "abrir",
                                                                         "estado": "completada"}]},
                           lambda: {"estado": "ejecutando", "tareas_activas": 1}, "codigo",
                           detener=lambda: detenidos.append(1) or {"respuesta": "Detuve todo: 1 tarea."},
                           panel=lambda: {"avisos": [], "rutinas": ["estudio"], "operaciones": {}})
    assert srv.iniciar()
    yield srv, detenidos
    srv.detener()


def _pedir(ruta, codigo="codigo", cuerpo=None):
    req = urllib.request.Request("http://127.0.0.1:18766" + ruta, data=json.dumps(cuerpo).encode() if cuerpo is not None else None,
                                 headers={"X-Jarvis-Codigo": codigo, "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=5) as r:
            return r.status, json.loads(r.read() or b"{}")
    except urllib.error.HTTPError as e:
        return e.code, {}


def test_celular_tiene_boton_de_detener_y_panel(servidor):
    _, detenidos = servidor
    assert _pedir("/api/detener", cuerpo={}) == (200, {"respuesta": "Detuve todo: 1 tarea."}) and detenidos == [1]
    assert _pedir("/api/detener", codigo="malo", cuerpo={})[0] == 403 and detenidos == [1]
    estado, panel = _pedir("/api/panel")
    assert estado == 200 and panel["rutinas"] == ["estudio"]
    assert _pedir("/api/panel", codigo="malo")[0] == 403
    estado, r = _pedir("/api/hablar", cuerpo={"texto": "abre spotify"})
    assert r["acciones"][0]["estado"] == "completada"
    assert _pedir("/api/estado")[1]["estado"] == "ejecutando"


def test_celular_sirve_la_app_nueva(servidor):
    with urllib.request.urlopen("http://127.0.0.1:18766/", timeout=5) as r:
        html = r.read().decode()
    assert 'id="orbe"' in html and 'id="detener"' in html and "/api/panel" in html


def test_fuera_de_casa_sin_tailscale(monkeypatch):
    monkeypatch.setattr(remoto, "ejecutable", lambda: None)
    assert remoto.estado() == {"instalado": False, "conectado": False, "ip": "", "dns": "", "https": False}
    assert remoto.enlace("abc") == ""
    ok, msg = remoto.activar_https()
    assert not ok and "instala Tailscale" in msg


def test_fuera_de_casa_con_tailscale(monkeypatch):
    llamadas = []

    def correr(args, **kw):
        llamadas.append(args[1:])
        if args[1:3] == ["status", "--json"]:
            salida = json.dumps({"BackendState": "Running", "Self": {"TailscaleIPs": ["100.101.102.103", "fd7a::1"],
                                                                     "DNSName": "laptop.tail1234.ts.net."}})
        elif args[1:3] == ["serve", "status"]:
            salida = json.dumps({"Web": {"laptop.tail1234.ts.net:443": {"Handlers": {"/": {"Proxy": "http://127.0.0.1:8765"}}}}})
        else:
            salida = ""
        return subprocess.CompletedProcess(args, 0, salida, "")

    monkeypatch.setattr(remoto, "ejecutable", lambda: "tailscale")
    monkeypatch.setattr(remoto.subprocess, "run", correr)
    est = remoto.estado(8765)
    assert est == {"instalado": True, "conectado": True, "ip": "100.101.102.103", "dns": "laptop.tail1234.ts.net", "https": True}
    assert remoto.enlace("abc", est) == "https://laptop.tail1234.ts.net/#c=abc"
    assert remoto.enlace("abc", dict(est, https=False), 8765) == "http://100.101.102.103:8765/#c=abc"
    assert remoto.activar_https(8765)[0]
    assert ["serve", "--bg", "http://127.0.0.1:8765"] in llamadas
    assert not any("funnel" in a for a in llamadas)  # nunca se publica en internet
