"""Usar Jarvis desde fuera de casa, con Tailscale (gratis para uso personal).

Tailscale crea una red privada y cifrada entre TUS aparatos (el portátil y el celular). Jarvis no queda
abierto a internet: solo los aparatos que inicien sesión con tu cuenta de Tailscale pueden llegar a él, y además
siguen necesitando el código secreto del QR.

Con «tailscale serve» el celular entra por https://<tu-portatil>.<tu-red>.ts.net/, con candado, y así el
navegador del teléfono deja usar el micrófono. Jarvis solo usa «serve» (dentro de tu red), nunca «funnel»
(que lo publicaría en internet).
"""
import json
import os
import shutil
import subprocess
import sys

_SIN_VENTANA = 0x08000000 if sys.platform == "win32" else 0  # CREATE_NO_WINDOW


def ejecutable():
    exe = shutil.which("tailscale")
    if exe:
        return exe
    for base in (os.environ.get("ProgramFiles", r"C:\Program Files"), os.environ.get("ProgramFiles(x86)", "")):
        ruta = os.path.join(base, "Tailscale", "tailscale.exe") if base else ""
        if ruta and os.path.exists(ruta):
            return ruta
    return None


def _correr(*args, tiempo=8):
    exe = ejecutable()
    if not exe:
        raise FileNotFoundError("Tailscale no está instalado")
    return subprocess.run([exe, *args], capture_output=True, text=True, timeout=tiempo, creationflags=_SIN_VENTANA)


def estado(puerto=None) -> dict:
    """{"instalado", "conectado", "ip", "dns", "https"} sin cambiar nada."""
    from . import config
    puerto = puerto or config.PUERTO_CELULAR
    salida = {"instalado": bool(ejecutable()), "conectado": False, "ip": "", "dns": "", "https": False}
    if not salida["instalado"]:
        return salida
    try:
        r = _correr("status", "--json")
        datos = json.loads(r.stdout or "{}")
    except (OSError, ValueError, subprocess.SubprocessError):
        return salida
    yo = datos.get("Self") or {}
    salida["conectado"] = datos.get("BackendState") == "Running"
    salida["ip"] = next((ip for ip in yo.get("TailscaleIPs") or [] if "." in ip), "")
    salida["dns"] = (yo.get("DNSName") or "").rstrip(".")
    try:
        servir = _correr("serve", "status", "--json")
        salida["https"] = f"127.0.0.1:{puerto}" in servir.stdout or f"localhost:{puerto}" in servir.stdout
    except (OSError, subprocess.SubprocessError):
        pass
    return salida


def enlace(codigo, est=None, puerto=None) -> str:
    """La dirección para el celular fuera de casa, con el código detrás de '#'. Vacío si no hay Tailscale."""
    from . import config
    est = est or estado(puerto)
    puerto = puerto or config.PUERTO_CELULAR
    if not est.get("conectado"):
        return ""
    if est.get("https") and est.get("dns"):
        return f"https://{est['dns']}/#c={codigo}"
    if est.get("ip"):
        return f"http://{est['ip']}:{puerto}/#c={codigo}"
    return ""


def activar_https(puerto=None) -> tuple:
    """Publica Jarvis con candado SOLO dentro de tu red de Tailscale. Devuelve (ok, mensaje)."""
    from . import config
    puerto = puerto or config.PUERTO_CELULAR
    try:
        r = _correr("serve", "--bg", f"http://127.0.0.1:{puerto}", tiempo=20)
    except FileNotFoundError:
        return False, "Primero instala Tailscale en el portátil y en el celular, con la misma cuenta."
    except (OSError, subprocess.SubprocessError) as e:
        return False, f"Tailscale no respondió: {e}"
    if r.returncode != 0:
        texto = (r.stderr or r.stdout or "").strip()
        if "https" in texto.lower() or "cert" in texto.lower():
            return False, ("En la página de administración de Tailscale activa «HTTPS Certificates» (en DNS) y "
                           "vuelve a intentarlo. Mientras tanto puedes entrar sin candado por la IP de Tailscale.")
        return False, "Tailscale no pudo activarlo: " + texto[:200]
    return True, "Listo: ya puedes usar Jarvis desde el celular fuera de casa."


def desactivar_https(puerto=None) -> bool:
    try:
        return _correr("serve", "--https=443", "off").returncode == 0
    except (OSError, subprocess.SubprocessError):
        return False
