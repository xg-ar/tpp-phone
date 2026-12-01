package ar.com.tpp.phone.prov

import ar.com.tpp.phone.logic.HolderForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ProvResultsTest {
    @Test
    fun startSent() = assertEquals(
        StartResult.Sent("abc", 30),
        parseStart(200, """{"id_verificacion":"abc","reenviar_en":30}""")
    )

    @Test
    fun startErrors() {
        assertEquals(StartResult.InvalidNumber, parseStart(400, """{"error":"numero_invalido"}"""))
        assertEquals(StartResult.RateLimited, parseStart(429, """{"error":"limite"}"""))
    }

    @Test
    fun startOddBodies() {
        assertEquals(StartResult.Failed, parseStart(502, "<html>Bad Gateway</html>"))
        assertEquals(StartResult.Failed, parseStart(200, ""))
        assertEquals(StartResult.Failed, parseStart(200, """{"reenviar_en":30}"""))
        assertEquals(StartResult.Failed, parseStart(-1, null))
    }

    @Test
    fun activated() = assertEquals(
        ActivationResult.Activated(LineConfig("5491162406120", "s3cr", "fs.xg.net.ar", "91162406120")),
        parseActivation(
            200,
            """{"usuario_sip":"5491162406120","contrasena":"s3cr","dominio":"fs.xg.net.ar","numero_para_interno":"91162406120","expira_registro":604800}"""
        )
    )

    @Test
    fun activationErrors() {
        assertEquals(
            ActivationResult.WrongCode(3),
            parseActivation(422, """{"error":"codigo_incorrecto","intentos_restantes":3}""")
        )
        assertEquals(ActivationResult.Expired, parseActivation(410, """{"error":"codigo_vencido"}"""))
        assertEquals(ActivationResult.ActivationFailed, parseActivation(503, """{"error":"activacion_fallida"}"""))
        assertEquals(ActivationResult.InvalidNumber, parseActivation(400, """{"error":"numero_invalido"}"""))
        assertEquals(ActivationResult.RateLimited, parseActivation(429, """{"error":"limite"}"""))
    }

    @Test
    fun activationOddBodies() {
        assertEquals(ActivationResult.Failed, parseActivation(422, """{"detail":[{"msg":"x"}]}"""))
        assertEquals(ActivationResult.Failed, parseActivation(503, ""))
        assertEquals(ActivationResult.Failed, parseActivation(200, """{"usuario_sip":"1"}"""))
        assertEquals(ActivationResult.Failed, parseActivation(-1, null))
    }

    @Test
    fun lineStatus() {
        assertEquals(LineStatus.ACTIVE, parseLineStatus(200, """{"estado":"activa"}"""))
        assertEquals(LineStatus.REPLACED, parseLineStatus(200, """{"estado":"reemplazada"}"""))
        assertEquals(LineStatus.UNAUTHORIZED, parseLineStatus(401, """{"error":"no_autorizado"}"""))
        assertEquals(LineStatus.UNKNOWN, parseLineStatus(429, """{"error":"limite"}"""))
        assertEquals(LineStatus.UNKNOWN, parseLineStatus(-1, null))
        assertEquals(LineStatus.UNKNOWN, parseLineStatus(200, "x"))
    }

    @Test
    fun passwordNeverInToString() =
        assertFalse(LineConfig("5491162406120", "s3cr", "fs.xg.net.ar", "91162406120").toString().contains("s3cr"))

    @Test
    fun helpKey() {
        assertEquals(HelpKeyResult.Created("K7QF-2MXP"), parseHelpKey(200, """{"clave":"K7QF-2MXP","vence_en_min":15}"""))
        assertEquals(HelpKeyResult.RateLimited, parseHelpKey(429, """{"error":"limite"}"""))
        assertEquals(HelpKeyResult.Failed, parseHelpKey(200, "{}"))
        assertEquals(HelpKeyResult.Failed, parseHelpKey(-1, null))
    }

    @Test
    fun claimWaitsForTheWhatsAppMessage() {
        assertEquals(ActivationResult.Pending, parseClaim(202, """{"estado":"pendiente"}"""))
        assertEquals(ActivationResult.Expired, parseClaim(410, """{"error":"codigo_vencido"}"""))
        assertEquals(
            ActivationResult.Activated(LineConfig("5491153282884", "s", "fs.xg.net.ar", "91153282884")),
            parseClaim(200, """{"usuario_sip":"5491153282884","contrasena":"s","dominio":"fs.xg.net.ar","numero_para_interno":"91153282884"}""")
        )
    }

    @Test
    fun testCall() {
        assertEquals(TestCallResult.SCHEDULED, parseTestCall(202, """{"en_segundos":60}"""))
        assertEquals(TestCallResult.IN_PROGRESS, parseTestCall(429, """{"error":"limite","motivo":"en_curso"}"""))
        assertEquals(TestCallResult.LIMIT_DAY, parseTestCall(429, """{"error":"limite","motivo":"linea"}"""))
        assertEquals(TestCallResult.BUSY, parseTestCall(429, """{"error":"limite","motivo":"global"}"""))
        assertEquals(TestCallResult.BUSY, parseTestCall(429, """{"error":"limite"}"""))
        assertEquals(TestCallResult.UNAVAILABLE, parseTestCall(503, """{"error":"no_disponible"}"""))
        assertEquals(TestCallResult.UNAUTHORIZED, parseTestCall(401, """{"error":"no_autorizado"}"""))
        assertEquals(TestCallResult.FAILED, parseTestCall(-1, null))
        assertEquals(TestCallResult.FAILED, parseTestCall(500, "<html>"))
    }

    @Test
    fun deleteAccount() {
        assertEquals(DeleteResult.DELETED, parseDeleteAccount(200))
        assertEquals(DeleteResult.UNAUTHORIZED, parseDeleteAccount(401))
        assertEquals(DeleteResult.FAILED, parseDeleteAccount(503))
        assertEquals(DeleteResult.FAILED, parseDeleteAccount(500))
        assertEquals(DeleteResult.FAILED, parseDeleteAccount(-1))
    }

    @Test
    fun invalidData422ParsesFields() {
        val body = """{"error":"datos_invalidos","campos":["docNumero","cp"]}"""
        assertEquals(ActivationResult.InvalidData(listOf("docNumero", "cp")), parseActivation(422, body))
        assertEquals(ActivationResult.InvalidData(listOf("docNumero", "cp")), parseClaim(422, body))
    }

    @Test
    fun wrongCode422StillWrongCode() {
        assertEquals(
            ActivationResult.WrongCode(2),
            parseActivation(422, """{"error":"codigo_incorrecto","intentos_restantes":2}""")
        )
    }

    @Test
    fun termsOutdated409() {
        val body = """{"error":"terminos_desactualizados","version":"2026-12-01"}"""
        assertEquals(ActivationResult.TermsOutdated("2026-12-01"), parseActivation(409, body))
        assertEquals(ActivationResult.TermsOutdated("2026-12-01"), parseClaim(409, body))
    }

    @Test
    fun updateRequired426() {
        assertEquals(ActivationResult.UpdateRequired, parseActivation(426, """{"error":"actualizar_app"}"""))
        assertEquals(ActivationResult.UpdateRequired, parseClaim(426, """{"error":"actualizar_app"}"""))
    }

    @Test
    fun lineStatusDefaultsToCompleteWhenFieldsMissing() {
        assertEquals(LineFlags(true, true), parseLineFlags(200, """{"estado":"activa"}"""))
        assertEquals(LineFlags(true, true), parseLineFlags(401, null))
    }

    @Test
    fun lineStatusReadsHolderFlags() {
        assertEquals(
            LineFlags(holderComplete = false, termsAccepted = true),
            parseLineFlags(200, """{"estado":"activa","titular_completo":false,"terminos_aceptados":true}""")
        )
        assertEquals(
            LineFlags(holderComplete = true, termsAccepted = false),
            parseLineFlags(200, """{"estado":"activa","titular_completo":true,"terminos_aceptados":false}""")
        )
    }

    @Test
    fun consentJsonHasVersionAndAppVersion() {
        val c = Consent(HolderForm(nombre = " Ana ", apellido = "Gómez"), "2026-11-26", "1.0.1")
        val a = c.aceptacionJson()
        assertEquals("2026-11-26", a.getString("version"))
        assertEquals("1.0.1", a.getString("app_version"))
        assertEquals(2, a.length())
        assertEquals("Ana", c.titularJson().getString("nombre"))
    }

    @Test
    fun holderSaveResults() {
        assertEquals(HolderSaveResult.Ok, parseHolderSave(200, """{"ok":true}"""))
        assertEquals(
            HolderSaveResult.TermsOutdated("v2"),
            parseHolderSave(409, """{"error":"terminos_desactualizados","version":"v2"}""")
        )
        assertEquals(
            HolderSaveResult.InvalidData(listOf("cp")),
            parseHolderSave(422, """{"error":"datos_invalidos","campos":["cp"]}""")
        )
        assertEquals(HolderSaveResult.Failed, parseHolderSave(401, null))
        assertEquals(HolderSaveResult.Failed, parseHolderSave(-1, null))
        assertEquals(HolderSaveResult.Failed, parseHolderSave(200, "x"))
    }

    @Test
    fun lineStateActiveWithFlags() = assertEquals(
        LineState(LineStatus.ACTIVE, LineFlags(holderComplete = false, termsAccepted = true)),
        parseLineState(200, """{"estado":"activa","titular_completo":false,"terminos_aceptados":true}""")
    )

    @Test
    fun lineStateActiveWithoutFlags() = assertEquals(
        LineState(LineStatus.ACTIVE, LineFlags(true, true)),
        parseLineState(200, """{"estado":"activa"}""")
    )

    @Test
    fun lineStateReplacedAndUnauthorized() {
        assertEquals(LineStatus.REPLACED, parseLineState(200, """{"estado":"reemplazada"}""").status)
        assertEquals(LineState(LineStatus.UNAUTHORIZED, LineFlags(true, true)), parseLineState(401, null))
    }

    @Test
    fun updateRequired426WithoutJsonBody() {
        assertEquals(ActivationResult.UpdateRequired, parseActivation(426, null))
        assertEquals(ActivationResult.UpdateRequired, parseActivation(426, "<html>"))
        assertEquals(ActivationResult.UpdateRequired, parseClaim(426, ""))
    }

    @Test
    fun deleteAllOnlyTrueOn200() {
        assertEquals(true, parseDeleteAll(200))
        listOf(401, 404, -1, 500).forEach { assertEquals(false, parseDeleteAll(it)) }
    }
}
