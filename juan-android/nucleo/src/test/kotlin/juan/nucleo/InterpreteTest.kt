package juan.nucleo

import juan.nucleo.Orden.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InterpreteTest {

    private fun o(t: String) = Interprete.interpretar(t)

    @Test fun abrirApps() {
        assertEquals(AbrirApp("whatsapp"), o("Abre WhatsApp"))
        assertEquals(AbrirApp("whatsapp"), o("ábreme guasap por favor"))
        assertEquals(AbrirApp("camara"), o("abre la cámara"))
        assertEquals(AbrirApp("youtube"), o("oye juan abre youtube"))
        assertEquals(AbrirApp("galeria"), o("puedes abrir la galería"))
    }

    @Test fun llamadas() {
        assertEquals(Llamar("mama"), o("llama a mamá"))
        assertEquals(Llamar("pedro perez"), o("llámale a Pedro Pérez"))
        assertEquals(Llamar("300 123 4567"), o("marca al trescientos ciento veintitres cuatro mil quinientos sesenta y siete"))
    }

    @Test fun mensajes() {
        assertEquals(Mensaje(App.WHATSAPP, "mama", "llego tarde"), o("manda un mensaje a mamá que llego tarde"))
        assertEquals(Mensaje(App.WHATSAPP, "pedro", "hola"), o("escríbele a Pedro por whatsapp diciendo hola"))
        assertEquals(Mensaje(App.SMS, "maria", "ya voy"), o("envía un mensaje de texto a María que ya voy"))
        assertEquals(Mensaje(App.WHATSAPP, "maria", "ya voy"), o("dile a maría que ya voy"))
        assertEquals(Mensaje(App.WHATSAPP, "carlos", ""), o("mándale un wasap a carlos"))
    }

    @Test fun alarmasYTemporizador() {
        assertEquals(Alarma(7, 0), o("pon una alarma a las siete"))
        assertEquals(Alarma(19, 30), o("pon una alarma a las siete y media de la tarde"))
        assertEquals(Alarma(5, 45), o("despiértame a las seis menos cuarto"))
        assertEquals(Alarma(1, 15), o("alarma a la una y cuarto"))
        assertEquals(Alarma(6, 20), o("pon la alarma para las 6:20"))
        assertEquals(Temporizador(300), o("pon un temporizador de cinco minutos"))
        assertEquals(Temporizador(5400), o("temporizador de una hora y media"))
        assertEquals(Temporizador(600), o("pon una alarma en diez minutos"))
    }

    @Test fun ajustes() {
        assertEquals(Linterna(true), o("prende la linterna"))
        assertEquals(Linterna(false), o("apaga la linterna"))
        assertEquals(Volumen(Nivel.SUBIR), o("sube el volumen"))
        assertEquals(Volumen(Nivel.MAXIMO), o("pon el volumen al máximo"))
        assertEquals(Volumen(Nivel.SILENCIO), o("pon el celular en silencio"))
        assertEquals(Brillo(Nivel.BAJAR), o("baja el brillo"))
        assertEquals(Ajuste(TipoAjuste.WIFI, true), o("activa el wifi"))
        assertEquals(Ajuste(TipoAjuste.BLUETOOTH, false), o("apaga el bluetooth"))
        assertEquals(Ajuste(TipoAjuste.GENERAL, null), o("abre la configuración"))
        assertEquals(Hora, o("¿qué hora es?"))
        assertEquals(Bateria, o("cuánta batería tengo"))
    }

    @Test fun archivos() {
        assertEquals(BuscarArchivo("factura", TipoArchivo.TODO), o("busca el archivo factura"))
        assertEquals(BuscarArchivo("", TipoArchivo.FOTO), o("muéstrame mis fotos"))
        assertEquals(BuscarArchivo("", TipoArchivo.FOTO), o("busca las fotos de hoy"))
        assertEquals(BuscarArchivo("contrato", TipoArchivo.DOCUMENTO), o("encuentra el documento que se llama contrato"))
        assertEquals(BorrarArchivo("captura", TipoArchivo.FOTO), o("borra la foto captura"))
        assertEquals(AbrirResultado(2), o("abre el segundo"))
        assertEquals(AbrirResultado(3), o("abre el número tres"))
        assertEquals(BorrarResultado(-1), o("elimina el último"))
    }

    @Test fun otros() {
        assertEquals(Camara, o("tómame una foto"))
        assertEquals(Navegar("parque simon bolivar"), o("cómo llego al parque simón bolívar"))
        assertEquals(YouTube("musica de dcm"), o("pon música de dcm en youtube"))
        assertEquals(Si, o("sí"))
        assertEquals(Si, o("dale"))
        assertEquals(No, o("no"))
        assertEquals(No, o("cancela"))
        assertEquals(Ayuda, o("qué puedes hacer"))
        assertTrue(o("blablabla cosas raras") is Desconocido)
    }

    @Test fun despertador() {
        assertEquals("abre whatsapp", Interprete.quitarDespertador("oye juan abre whatsapp", "Oye Juan"))
        assertEquals("", Interprete.quitarDespertador("hey juan", "oye juan"))
        assertEquals("que hora es", Interprete.quitarDespertador("bueno oye juan que hora es", "oye juan"))
        assertNull(Interprete.quitarDespertador("abre whatsapp", "oye juan"))
        assertEquals("hola", Interprete.quitarDespertador("computadora hola", "computadora"))
    }

    @Test fun numerosYTexto() {
        assertEquals("3001234567", Numeros.digitos("tres cero cero uno dos tres cuatro cinco seis siete"))
        assertEquals("pon 25 minutos", Numeros.aCifras("pon veinticinco minutos"))
        assertEquals("una alarma a las 7", Numeros.aCifras("una alarma a las siete"))
        assertEquals("ñandu cafe", Texto.normalizar("¡Ñandú CAFÉ!"))
        assertEquals("Mamá", Texto.mejorCoincidencia("mama", listOf("Pedro", "Mamá", "Mamá Casa")) { it })
        assertEquals("WhatsApp", Texto.mejorCoincidencia("whatsapp", listOf("WhatsApp Business", "WhatsApp", "Chrome")) { it })
        assertEquals("YouTube", Texto.mejorCoincidencia("yutub", listOf("YouTube", "Spotify")) { it })
        assertNull(Texto.mejorCoincidencia("zzz", listOf("YouTube", "Spotify")) { it })
    }
}

class LibreTest {
    private fun o(t: String) = Interprete.interpretar(t)

    @Test fun frasesLibres() {
        assertEquals(AbrirApp("whatsapp"), o("quiero abrir whatsapp"))
        assertEquals(AbrirApp("calculadora"), o("bueno juan me podrías abrir la calculadora por favor"))
        assertEquals(Llamar("mama"), o("quiero hablar con mi mamá"))
        assertEquals(Llamar("pedro"), o("me puedes llamar a pedro"))
        assertEquals(BuscarArchivo("", TipoArchivo.FOTO), o("quiero ver mis fotos"))
        assertEquals(AbrirApp("spotify"), o("pon spotify"))
        assertEquals(Alarma(6, 0), o("necesito que me pongas una alarma a las seis"))
    }

    @Test fun charla() {
        assertTrue(o("Hola Juan") is Desconocido)
        kotlin.test.assertNotNull(Conversacion.responder("Hola Juan"))
        kotlin.test.assertNotNull(Conversacion.responder("buenos días juan"))
        kotlin.test.assertNotNull(Conversacion.responder("¿cómo estás?"))
        kotlin.test.assertNotNull(Conversacion.responder("cuéntame un chiste"))
        kotlin.test.assertNotNull(Conversacion.responder("muchas gracias"))
        kotlin.test.assertNotNull(Conversacion.responder("quién eres"))
        assertNull(Conversacion.responder("explícame la fotosíntesis"))
    }
}
