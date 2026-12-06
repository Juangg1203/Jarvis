# Juan — asistente de voz para el celular (Android)

App nativa que maneja el teléfono por voz, en español y **sin internet** (reconocimiento de voz Vosk dentro del teléfono).
Mismo estilo que Jarvis del PC: fondo oscuro, violeta y orbe dorado.

## Qué sabe hacer
| Dile… | Hace |
|---|---|
| «Oye Juan, abre WhatsApp» | Abre cualquier app instalada |
| «Llama a mamá» | **Pregunta** «¿Llamo a Mamá?» y llama si dices «sí» |
| «Mándale un mensaje a Pedro que ya voy» | Deja el WhatsApp (o SMS) **escrito y listo**; tú pulsas enviar |
| «Pon una alarma a las 6 y media» / «Temporizador de 10 minutos» | Alarmas y temporizadores |
| «Prende la linterna», «Sube el volumen», «Baja el brillo», «Pon el celular en silencio» | Ajustes rápidos |
| «Abre el wifi», «Activa el bluetooth», «Abre la configuración» | Ajustes del sistema |
| «Busca mis fotos», «Busca el documento factura», «Abre el segundo» | Busca y abre archivos |
| «Borra la foto captura» | **Pregunta** antes de borrar |
| «¿Qué hora es?», «¿Cuánta batería tengo?», «Cómo llego al centro», «Pon música de DCM en YouTube» | Otros |

También puedes tocar el orbe para hablar o escribir abajo.

### Conversar de todo (v1.1)
- Saludos, chistes, «¿cómo estás?», «¿quién eres?»… funcionan siempre, sin internet.
- Frases libres: «quiero hablar con mi mamá», «necesito ver mis fotos», «pon spotify».
- **Cerebro de conversación opcional**: en ⚙️ Ajustes → «Descargar cerebro de conversación». Es una IA pequeña
  (Qwen2.5 0.5B, Apache 2.0, ~550 MB) que se baja una vez por wifi y luego corre dentro del celular, sin internet.

## Instalar en el celular
1. Descarga el APK desde **Releases** del repositorio (el más nuevo que empiece por `juan-v1.0-`).
2. Ábrelo en el teléfono. Si Android lo pide, permite «Instalar apps desconocidas» para el navegador o Archivos.
3. Abre **Juan** y acepta los permisos (micrófono, contactos, llamadas, archivos).
4. La primera vez tarda unos segundos en preparar el oído (copia el modelo de voz).
5. En ⚙️ Ajustes puedes cambiar la palabra («Oye Juan»), activar «Escuchar con la app cerrada» y dar los permisos extra.

En Honor/Huawei: en ⚙️ pulsa «Que el ahorro de batería no me cierre» y en Ajustes del teléfono → Batería → Inicio de apps, deja a Juan en «Gestionar manualmente» con todo activado.

## Desarrollo
- `nucleo/`: cerebro en Kotlin puro (entiende las frases). Pruebas: `./gradlew :nucleo:test` (no necesita Android).
- `app/`: app Android (Kotlin, sin Google Play Services).
- El APK se compila en GitHub Actions (`.github/workflows/juan-apk.yml`), que también descarga el modelo de voz `vosk-model-small-es-0.42`.
- Firma fija opcional: secretos `JUAN_KEYSTORE_B64` (keystore en base64, alias `juan`) y `JUAN_KEYSTORE_PASS`. Sin ellos se firma con clave de depuración (para actualizar habría que desinstalar antes).
