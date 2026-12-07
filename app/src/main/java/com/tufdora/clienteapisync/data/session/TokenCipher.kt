package com.tufdora.clienteapisync.data.session

/**
 * Contrato para cifrar y descifrar el token de sesión antes de persistirlo en disco.
 */
interface TokenCipher {
    fun encrypt(plain: String): String

    fun decrypt(cipherText: String): String?
}
