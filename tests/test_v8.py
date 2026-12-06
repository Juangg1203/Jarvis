"""Pruebas de Jarvis 2.0, fases 1 a 3: cronómetro, contratos, registro, ejecutor, cola de tareas y emergencia."""
import io
import json
import threading
import time

import pytest

from jarvis import ollama
from jarvis.comandos import Cerebro, Respuesta
from jarvis.nucleo import ejecutor, tareas, tiempos
from jarvis.nucleo.contratos import EstadoAccion, Paso, Permiso, Plan
from jarvis.nucleo.eventos import Bus, bus
from jarvis.nucleo.nucleo import Nucleo
from jarvis.nucleo.registro import registro


# ---------- Fase 1: cronómetro ----------
def test_cronometro_mide_y_guarda_cada_etapa():
    m = tiempos.nueva("abre la calculadora", "voz", reconocimiento=0.8)
    with tiempos.medir("comprension"):
        time.sleep(0.01)
    tiempos.sumar("ejecucion", 0.2)
    tiempos.sumar("ejecucion", 0.1)
    tiempos.primera_vez("sintesis", 0.3)
    tiempos.primera_vez("sintesis", 9.0)  # solo cuenta la primera frase
    tiempos.ruta("reglas")
    tiempos.marcar("primera_frase")
    tiempos.terminar()
    assert m.guardada and m.etapas["comprension"] >= 0.01
    guardado = tiempos.leer()[-1]
    assert guardado["reconocimiento"] == 0.8 and guardado["ejecucion"] == pytest.approx(0.3)
    assert guardado["sintesis"] == 0.3 and guardado["ruta"] == "reglas"
    tiempos.terminar()  # no se guarda dos veces
    assert len(tiempos.leer()) == 1


def test_informe_de_tiempos_dice_lo_mas_lento():
    assert "Todavía no" in tiempos.informe()
    for respuesta in (2.0, 3.0, 4.0):
        tiempos.nueva("hola")
        tiempos.sumar("comprension", 0.01)
        tiempos.sumar("respuesta", respuesta)
    tiempos.terminar()
    r = tiempos.resumen()
    assert r["_ordenes"] == 3 and r["respuesta"]["mediana"] == 3.0
    informe = tiempos.informe()
    assert "últimas 3 órdenes" in informe and "Lo más lento es escribir la respuesta" in informe


# ---------- Fase 2: contratos y registro ----------
def test_registro_tiene_todas_las_herramientas_con_permiso():
    r = registro()
    nombres = {h.nombre for h in r.todas()}
    assert {"abrir", "eliminar", "volumen", "crear_recordatorio", "buscar_internet"} <= nombres
    assert r.obtener("eliminar").permiso == Permiso.DESTRUCTIVO
    assert r.obtener("energia").permiso == Permiso.SENSIBLE
    assert r.obtener("buscar_archivos").permiso == Permiso.LECTURA and r.obtener("buscar_archivos").habilidad == "files"
    assert r.obtener("buscar_internet").permiso == Permiso.EXTERNO


def test_registro_valida_y_corrige_parametros():
    r = registro()
    limpio, errores = r.validar("volumen", {"nivel": "30"})
    assert not errores and limpio["nivel"] == 30
    _, errores = r.validar("abrir", {})
    assert errores and "objetivo" in errores[0]
    _, errores = r.validar("crear_recordatorio", {"fecha_hora": "2030-01-01T10:00", "tipo": "fiesta"})
    assert any("debe ser uno de" in e for e in errores)
    _, errores = r.validar("no_existe", {})
    assert "No existe" in errores[0]
    r.activar("bateria", False)
    try:
        assert "desactivada" in r.validar("bateria", {})[1][0]
    finally:
        r.activar("bateria", True)


def test_plan_detecta_dependencias_invalidas():
    bueno = Plan("abrir spotify y poner dcm", [Paso("abrir", {"objetivo": "spotify"}),
                                             Paso("reproducir_musica", {"consulta": "dcm"}, depende_de=[0])])
    assert bueno.validar() == []
    malo = Plan("x", [Paso("abrir", depende_de=[1]), Paso("abrir")])
    assert malo.validar()


# ---------- Fase 3: ejecutor (acciones con estado real) ----------
def _eventos():
    vistos = []
    baja = bus.suscribir("accion", lambda e: vistos.append(e.datos["accion"]))
    return vistos, baja


def test_ejecutor_completa_y_verifica():
    c = Cerebro()
    vistos, baja = _eventos()
    try:
        r, accion = ejecutor.ejecutar("recordar_dato", {"dato": "Su proyecto es El Monte"},
                                      lambda n, p: Respuesta("Guardado.") if c.memoria.recordar(p["dato"]) else None, c)
    finally:
        baja()
    assert accion.estado == EstadoAccion.COMPLETADA and accion.verificada is True
    assert [v["estado"] for v in vistos] == ["iniciada", "completada"]
    assert ejecutor.texto_para_modelo(r.texto, accion).startswith("[RESULTADO: completada]")


def test_ejecutor_detecta_si_no_quedo_hecho():
    c = Cerebro()
    # la herramienta dice «Guardado» pero no guardó nada: la comprobación lo descubre
    r, accion = ejecutor.ejecutar("recordar_dato", {"dato": "algo"}, lambda n, p: Respuesta("Guardado."), c)
    assert accion.estado == EstadoAccion.FALLIDA and accion.verificada is False
    assert "NO digas que se hizo" in ejecutor.texto_para_modelo(r.texto, accion)


def test_ejecutor_fallo_pendiente_y_parametros_malos():
    c = Cerebro()
    _, a = ejecutor.ejecutar("abrir", {"objetivo": "zzz"}, lambda n, p: Respuesta("No encontré nada.", "triste"), c)
    assert a.estado == EstadoAccion.FALLIDA

    def pide_si(n, p):
        c.pendiente_accion = ("apagar", lambda: "Apagando.")
        return Respuesta("¿Seguro que apago el computador?", "preocupado")
    r, a = ejecutor.ejecutar("energia", {"accion": "apagar"}, pide_si, c)
    assert a.estado == EstadoAccion.PENDIENTE and "todavía NO está hecho" in ejecutor.texto_para_modelo(r.texto, a)

    llamado = []
    r, a = ejecutor.ejecutar("abrir", {}, lambda n, p: llamado.append(1), c)
    assert a.estado == EstadoAccion.FALLIDA and not llamado and "Parámetros no válidos" in r.texto


def test_ejecutor_usa_herramientas_reales_de_jarvis():
    from jarvis.ia import Conversador
    conv = Conversador(Cerebro())
    texto, accion = conv._usar("crear_recordatorio", {"fecha_hora": "2099-05-01T08:00", "mensaje": "dentista"},
                               lambda r: None)
    assert accion.estado == EstadoAccion.COMPLETADA and accion.verificada is True
    assert texto.startswith("[RESULTADO: completada]")


# ---------- Fase 3: cola de tareas, interrupción y emergencia ----------
def _esperar(cond, segundos=3):
    fin = time.time() + segundos
    while time.time() < fin:
        if cond():
            return True
        time.sleep(0.01)
    return False


def test_hablar_interrumpe_la_conversacion_anterior():
    cola = tareas.ColaTareas(Bus())
    empezo, resultado = threading.Event(), {}

    def pensar_mucho():
        empezo.set()
        while True:  # como un modelo escribiendo: revisa en cada trozo si lo cancelaron
            tareas.comprobar()
            time.sleep(0.01)

    hilo = threading.Thread(target=lambda: resultado.setdefault("vieja", cola.conversar("larga", pensar_mucho)))
    hilo.start()
    assert empezo.wait(2)
    resultado["nueva"] = cola.conversar("nueva", lambda: "te atiendo")
    hilo.join(2)
    assert resultado == {"vieja": None, "nueva": "te atiendo"}
    estados = {t.descripcion: t.estado for t in cola.historial()}
    assert estados == {"larga": "cancelada", "nueva": "completada"}


def test_tareas_de_fondo_siguen_y_el_boton_de_emergencia_las_detiene():
    n = Nucleo(Bus())
    detenido, empezo = [], threading.Event()
    n.al_detener.append(lambda: detenido.append(True))

    def escribir_documento():
        empezo.set()
        while True:
            tareas.comprobar()
            time.sleep(0.01)

    t = n.tareas.lanzar("Escribir documento", escribir_documento)
    assert empezo.wait(2)
    assert n.tareas.conversar("hola", lambda: "hola") == "hola"  # se puede conversar mientras tanto
    assert t.estado == "en_curso"
    assert n.detener_todo() == 1 and detenido == [True]
    assert _esperar(lambda: t.estado == "cancelada")
    assert n.resumen()["historial"][0]["descripcion"] == "Escribir documento"


def test_cancelado_no_se_lo_traga_un_except_exception():
    t = tareas.Tarea("x")
    t.cancelar()
    tareas._local.tarea = t
    try:
        with pytest.raises(tareas.Cancelado):
            try:
                tareas.comprobar()
            except Exception:
                pytest.fail("Cancelado no debe ser una Exception normal")
    finally:
        tareas._local.tarea = None


def test_frases_de_emergencia_e_informe():
    assert Nucleo.es_emergencia("detente") and Nucleo.es_emergencia("para todo")
    assert not Nucleo.es_emergencia("para la musica")
    assert Nucleo.es_informe_tiempos("cuanto tardas en responder")
    assert Nucleo.es_informe_tiempos("dame el informe de tiempos")
    assert not Nucleo.es_informe_tiempos("cuanto tardas en llegar a bogota")


# ---------- Ollama: cancelar a mitad y no inventar acciones ----------
class _R(io.BytesIO):
    def __enter__(self):
        return self

    def __exit__(self, *a):
        return False


def _stream(*contenidos):
    return _R("\n".join(json.dumps({"message": {"content": c}}) for c in contenidos).encode()
              + b"\n" + json.dumps({"done": True}).encode())


def test_ollama_no_dice_acciones_inventadas_entre_corchetes(monkeypatch):
    conv = ollama.ConversadorOllama(Cerebro())
    monkeypatch.setattr(conv, "_chat", lambda cuerpo: _stream("[Vale!] ", "[Tocando una canción ", "de rock...]"))
    frases, textos = [], []
    total = conv.responder("que voz tienes", textos.append, frases.append, lambda e: None, lambda r: None)
    assert frases == [] and total.strip() == ""


def test_ollama_quita_la_accion_pero_deja_lo_demas(monkeypatch):
    conv = ollama.ConversadorOllama(Cerebro())
    monkeypatch.setattr(conv, "_chat", lambda cuerpo: _stream("[riendo] Claro. ", "[Abriendo Spotify] ",
                                                               "¿Qué canción quieres?"))
    frases = []
    conv.responder("pon musica", lambda t: None, frases.append, lambda e: None, lambda r: None)
    assert " ".join(frases) == "Claro. ¿Qué canción quieres?"


def test_ollama_se_detiene_si_cancelas_y_no_deja_la_charla_a_medias(monkeypatch):
    conv = ollama.ConversadorOllama(Cerebro())
    t = tareas.Tarea("charla", "conversacion")

    def chat(cuerpo):
        t.cancelar()  # lo interrumpes justo cuando empieza a responder
        return _stream("Hola, ", "esto es largo. ", "Muy largo.")

    monkeypatch.setattr(conv, "_chat", chat)
    tareas._local.tarea = t
    try:
        with pytest.raises(tareas.Cancelado):
            conv.responder("cuentame algo", lambda x: None, lambda x: None, lambda e: None, lambda r: None)
    finally:
        tareas._local.tarea = None
    assert conv.historial == []
