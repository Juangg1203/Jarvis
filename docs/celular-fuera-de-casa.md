# Jarvis en el celular, desde cualquier lugar (v8.1)

La app del celular es ahora Jarvis completo: el orbe con el estado real del PC (escuchando, razonando,
ejecutando, hablando, error), la conversación con las acciones y su estado (✓ hecha, ⏸ espera tu «sí», ✗ falló),
el botón ⏹ para detener todo, la agenda con recordatorios y rutinas, las operaciones en curso, las alertas de
seguridad y respuestas habladas. El cerebro sigue siendo el portátil, así que tiene que estar encendido.

## En casa
Ajustes → Celular → activar y escanear el QR (igual que antes).

## Fuera de casa, con Tailscale (gratis para uso personal)
Tailscale crea una red privada y cifrada solo entre tus aparatos. Jarvis **no** queda abierto a internet: solo
los aparatos con tu cuenta de Tailscale llegan a él, y además necesitan el código secreto del QR.

1. Instala Tailscale en el portátil (tailscale.com/download) e inicia sesión.
2. Instala la app Tailscale en el celular e inicia sesión con **la misma cuenta**.
3. En Jarvis: Ajustes → Celular → «Fuera de casa» → **Activar con candado (HTTPS)**. Jarvis ejecuta
   `tailscale serve --bg http://127.0.0.1:8765` (solo dentro de tu red; nunca usa `funnel`).
   Si Tailscale pide activar los certificados HTTPS, se hace una vez en la página de administración (DNS → HTTPS).
4. Escanea el segundo QR («Fuera de casa») con el celular y añádelo a la pantalla de inicio.

Con candado, el botón de micrófono propio del celular funciona (el navegador solo lo permite con https).

Para apagarlo: `tailscale serve --https=443 off`, o desactiva la app del celular en Ajustes.

## Pendiente (fase nueva)
Modo «sin PC»: cuando el portátil esté apagado, el celular conversará, tomará notas y pondrá recordatorios con una
IA pequeña dentro del propio teléfono. Sin el PC no puede abrir programas ni archivos del computador.
