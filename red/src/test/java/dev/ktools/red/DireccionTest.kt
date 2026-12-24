package dev.ktools.red

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DireccionTest {
    private fun ver(t: String) = Direccion.de(t)?.let { listOf(it.host, it.puerto, it.carpeta, it.cifrada) }

    @Test fun seEntiendeComoSePegue() {
        assertEquals(listOf("192.168.1.20", null, "", null), ver(" 192.168.1.20 "))
        assertEquals(listOf("nas", null, "comun/fotos", null), ver("\\\\nas\\comun\\fotos\\"))
        assertEquals(listOf("nas.local", 5006, "fotos", true), ver("https://nas.local:5006/fotos/"))
        assertEquals(listOf("nas", 8080, "", false), ver("http://nas:8080"))
        assertEquals(listOf("casa", 2222, "srv", null), ver("sftp://ana@casa:2222/srv"))
        assertEquals(listOf("fe80::1", null, "", null), ver("fe80::1"))
        assertEquals(listOf("fe80::1", 445, "a", null), ver("smb://[fe80::1]:445/a"))
    }

    @Test fun loQueNoEsUnaDireccion() {
        for (t in listOf("", "  ", "mi nas", "nas:0", "nas:abc", "https://", "nas:70000", "[fe80::1]x")) assertNull(t, ver(t))
    }
}
