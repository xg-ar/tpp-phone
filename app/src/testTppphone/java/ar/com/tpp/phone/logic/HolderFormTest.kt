// SPDX-License-Identifier: GPL-3.0-or-later
package ar.com.tpp.phone.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HolderFormTest {
    private fun valid() = HolderForm(
        nombre = "Ana", apellido = "Pérez", docTipo = DocType.DNI, docNumero = "12345678",
        calle = "Mitre 123", localidad = "Rosario", provincia = "Santa Fe", pais = "AR"
    )

    @Test
    fun validFormHasNoErrors() = assertTrue(valid().errors().isEmpty())

    @Test
    fun dniWithDotsIsValidAndSentWithoutDots() {
        val f = valid().copy(docNumero = "12.345 678")
        assertTrue(f.errors().isEmpty())
        assertEquals("12345678", f.toJson().getString("doc_numero"))
        assertEquals("DNI", f.toJson().getString("doc_tipo"))
    }

    @Test
    fun dniSixDigitsIsError() =
        assertEquals(setOf(HolderField.DOC_NUMERO), valid().copy(docNumero = "123456").errors())

    @Test
    fun otherDocRequiresCountry() {
        val f = valid().copy(docTipo = DocType.OTRO, docNumero = "AB1234", docPais = null)
        assertEquals(setOf(HolderField.DOC_PAIS), f.errors())
        assertTrue(f.copy(docPais = "PY").errors().isEmpty())
        assertEquals(setOf(HolderField.DOC_NUMERO), f.copy(docPais = "PY", docNumero = "AB").errors())
    }

    @Test
    fun dniIgnoresCountry() {
        val f = valid().copy(docPais = "PY")
        assertTrue(f.errors().isEmpty())
        assertTrue(f.toJson().isNull("doc_pais"))
    }

    @Test
    fun namesAcceptAccentsApostropheHyphen() {
        assertTrue(valid().copy(nombre = "María-José", apellido = "O'Brien Ñandú").errors().isEmpty())
    }

    @Test
    fun namesRejectDigits() {
        assertEquals(
            setOf(HolderField.NOMBRE, HolderField.APELLIDO),
            valid().copy(nombre = "Ana2", apellido = "").errors()
        )
    }

    @Test
    fun argentinaProvinceMustBeInList() {
        assertEquals(24, AR_PROVINCES.size)
        assertEquals(setOf(HolderField.PROVINCIA), valid().copy(provincia = "Narnia").errors())
        assertTrue(valid().copy(provincia = "Ciudad Autónoma de Buenos Aires").errors().isEmpty())
    }

    @Test
    fun foreignProvinceIsFreeText() {
        assertTrue(valid().copy(pais = "PY", provincia = "Alto Paraná").errors().isEmpty())
        assertEquals(setOf(HolderField.PROVINCIA), valid().copy(pais = "PY", provincia = "A").errors())
    }

    @Test
    fun otherFieldLimits() {
        assertEquals(
            setOf(HolderField.CALLE, HolderField.PISO, HolderField.LOCALIDAD, HolderField.CP, HolderField.PAIS),
            valid().copy(
                calle = "ab", piso = "x".repeat(21), localidad = "R", cp = "1".repeat(11), pais = ""
            ).errors()
        )
    }

    @Test
    fun optionalFieldsAreNullInJson() {
        val j = valid().toJson()
        assertTrue(j.isNull("piso"))
        assertTrue(j.isNull("cp"))
        assertTrue(j.isNull("doc_pais"))
        assertEquals("Mitre 123", j.getString("calle"))
        assertFalse(j.has("docPais"))
    }

    @Test
    fun mapRoundTripKeepsEverything() {
        val f = HolderForm(
            "Ana", "Pérez", DocType.OTRO, "AB1234", "PY", "Mitre 123", "2B", "Asunción", "Central", "PY", "1234"
        )
        assertEquals(f, holderFormFromMap(f.toMap()))
        assertEquals(HolderForm(), holderFormFromMap(emptyMap()))
    }

    @Test
    fun typographicApostropheAccepted() =
        assertTrue(valid().copy(apellido = "D’Angelo", nombre = "O'Neil").errors().isEmpty())

    @Test
    fun otherDocNonAsciiRejected() = assertEquals(
        setOf(HolderField.DOC_NUMERO),
        valid().copy(docTipo = DocType.OTRO, docNumero = "ÑA1234", docPais = "PY").errors()
    )

    @Test
    fun otherDocNormalizedInJson() {
        val f = valid().copy(docTipo = DocType.OTRO, docNumero = "ab-12.34", docPais = "py")
        assertTrue(f.errors().isEmpty())
        assertEquals("AB1234", f.toJson().getString("doc_numero"))
        assertEquals("PY", f.toJson().getString("doc_pais"))
    }

    @Test
    fun lowercasePaisNormalized() {
        val f = valid().copy(pais = " ar ")
        assertTrue(f.errors().isEmpty())
        assertEquals("AR", f.toJson().getString("pais"))
    }

    @Test
    fun dniBoundaries() {
        assertTrue(valid().copy(docNumero = "1234567").errors().isEmpty())
        assertTrue(valid().copy(docNumero = "12345678").errors().isEmpty())
        assertEquals(setOf(HolderField.DOC_NUMERO), valid().copy(docNumero = "123456").errors())
        assertEquals(setOf(HolderField.DOC_NUMERO), valid().copy(docNumero = "123456789").errors())
    }

    @Test
    fun nfdNameIsAccepted() {
        val nfd = java.text.Normalizer.normalize("Pérez", java.text.Normalizer.Form.NFD)
        val f = valid().copy(apellido = nfd)
        assertTrue(f.errors().isEmpty())
        assertEquals("Pérez", f.toJson().getString("apellido"))
    }

    @Test
    fun namesNeedALetterAfterEverySeparator() {
        // prov: [^\W\d_]+(?:[ '’-][^\W\d_]+)* — no separator before a space, at the end, or doubled.
        for (bad in listOf("D' Angelo", "Ana -María", "María-", "O''Brien", "-Ana", "Ana' ")) {
            assertEquals(bad, setOf(HolderField.NOMBRE), valid().copy(nombre = bad).errors())
            assertEquals(bad, setOf(HolderField.APELLIDO), valid().copy(apellido = bad).errors())
        }
    }

    @Test
    fun nameWhitespaceIsCollapsedAndSent() {
        val f = valid().copy(nombre = "  Ana   María ", apellido = "De\u00a0la  Cruz")
        assertTrue(f.errors().isEmpty())
        assertEquals("Ana María", f.toJson().getString("nombre"))
        assertEquals("De la Cruz", f.toJson().getString("apellido"))
    }

    @Test
    fun nameLengthCountsCodePointsAfterCollapsing() {
        val astral = "\uD835\uDC00" // MATHEMATICAL BOLD CAPITAL A, a letter in two UTF-16 units
        assertTrue(valid().copy(nombre = "a".repeat(60)).errors().isEmpty())
        assertEquals(setOf(HolderField.NOMBRE), valid().copy(nombre = "a".repeat(61)).errors())
        assertTrue(valid().copy(nombre = astral.repeat(60)).errors().isEmpty())
        assertEquals(setOf(HolderField.NOMBRE), valid().copy(nombre = astral.repeat(61)).errors())
        // 30 + 1 + 29 = 60 after collapsing the run of spaces.
        assertTrue(valid().copy(nombre = "a".repeat(30) + "     " + "b".repeat(29)).errors().isEmpty())
        assertTrue(valid().copy(nombre = "a").errors().isEmpty())
    }

    @Test
    fun controlCharactersRejectedInFreeText() {
        for (c in listOf("\u001b", "\n", "\r", "\t", "\u0000")) {
            assertEquals(c, setOf(HolderField.NOMBRE), valid().copy(nombre = "Ana${c}María").errors())
            assertEquals(c, setOf(HolderField.APELLIDO), valid().copy(apellido = "Pérez$c").errors())
            assertEquals(c, setOf(HolderField.CALLE), valid().copy(calle = "Mitre${c}123").errors())
            assertEquals(c, setOf(HolderField.PISO), valid().copy(piso = "${c}2B").errors())
            assertEquals(c, setOf(HolderField.LOCALIDAD), valid().copy(localidad = "Rosario$c").errors())
            assertEquals(c, setOf(HolderField.PROVINCIA), valid().copy(pais = "PY", provincia = "Alto${c}Paraná").errors())
            assertEquals(c, setOf(HolderField.CP), valid().copy(cp = "2000$c").errors())
        }
    }

    @Test
    fun freeTextLengthsCountCodePoints() {
        val astral = "\uD83C\uDFE0" // one code point, two UTF-16 units
        assertTrue(valid().copy(calle = astral.repeat(100)).errors().isEmpty())
        assertEquals(setOf(HolderField.CALLE), valid().copy(calle = astral.repeat(101)).errors())
        assertEquals(setOf(HolderField.CALLE), valid().copy(calle = "a$astral").errors())
        assertTrue(valid().copy(calle = "ab$astral").errors().isEmpty())
        assertEquals(setOf(HolderField.LOCALIDAD), valid().copy(localidad = astral).errors())
        assertTrue(valid().copy(localidad = astral.repeat(60)).errors().isEmpty())
        assertEquals(setOf(HolderField.LOCALIDAD), valid().copy(localidad = astral.repeat(61)).errors())
        assertTrue(valid().copy(piso = astral.repeat(20)).errors().isEmpty())
        assertEquals(setOf(HolderField.PISO), valid().copy(piso = astral.repeat(21)).errors())
        assertTrue(valid().copy(cp = astral.repeat(10)).errors().isEmpty())
        assertEquals(setOf(HolderField.CP), valid().copy(cp = astral.repeat(11)).errors())
        assertEquals(setOf(HolderField.PROVINCIA), valid().copy(pais = "PY", provincia = astral).errors())
        assertTrue(valid().copy(pais = "PY", provincia = astral.repeat(60)).errors().isEmpty())
        assertEquals(setOf(HolderField.PROVINCIA), valid().copy(pais = "PY", provincia = astral.repeat(61)).errors())
    }

    @Test
    fun dniAcceptsHyphensLikeProv() {
        val f = valid().copy(docNumero = "12-345-678")
        assertTrue(f.errors().isEmpty())
        assertEquals("12345678", f.toJson().getString("doc_numero"))
    }

    @Test
    fun dniRejectsNonAsciiDigits() {
        // Arabic-Indic and full-width digits: prov's [0-9] takes only ASCII.
        assertEquals(setOf(HolderField.DOC_NUMERO), valid().copy(docNumero = "\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668").errors())
        assertEquals(setOf(HolderField.DOC_NUMERO), valid().copy(docNumero = "\uFF11\uFF12\uFF13\uFF14\uFF15\uFF16\uFF17").errors())
    }
}
