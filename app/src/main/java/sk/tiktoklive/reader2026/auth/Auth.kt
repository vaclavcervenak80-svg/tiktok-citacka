package sk.tiktoklive.reader2026.auth

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

enum class AuthMode { LOCAL_ONLY, FIREBASE }

data class AuthUser(val email: String, val mode: AuthMode)

sealed interface AuthResult {
    data class Ok(val user: AuthUser) : AuthResult
    data class Error(val messageSk: String) : AuthResult
}

/**
 * Prihlásenie email + heslo.
 * Bez google-services.json beží LOCAL_ONLY: účet je len v telefóne,
 * heslo sa ukladá ako salt+SHA-256 hash, nikdy v čitateľnej podobe.
 * Firebase režim sa zapne až po pridaní google-services.json a Firebase
 * závislostí (návod v Navod.txt), dovtedy sa nič neposiela na server.
 */
interface AuthRepository {
    fun mode(hasFirebaseConfig: Boolean): AuthMode =
        if (hasFirebaseConfig) AuthMode.FIREBASE else AuthMode.LOCAL_ONLY
    fun register(email: String, password: String): AuthResult
    fun login(email: String, password: String): AuthResult
}

object Passwords {
    fun hash(password: String, saltB64: String): String {
        val salt = Base64.getDecoder().decode(saltB64)
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        return Base64.getEncoder().encodeToString(md.digest(password.toByteArray(Charsets.UTF_8)))
    }
    fun newSalt(): String {
        val b = ByteArray(16); SecureRandom().nextBytes(b)
        return Base64.getEncoder().encodeToString(b)
    }
    fun validEmail(email: String): Boolean =
        Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(email.trim())
    fun validPassword(password: String): Boolean = password.length >= 6
}

/** Miestny účet uložený cez nastavenia (email, salt, hash). */
class LocalAuthRepository(
    private val load: () -> Triple<String, String, String>,
    private val save: (String, String, String) -> Unit
) : AuthRepository {
    override fun register(email: String, password: String): AuthResult {
        val e = email.trim().lowercase()
        if (!Passwords.validEmail(e)) return AuthResult.Error("Zadaj platný email.")
        if (!Passwords.validPassword(password))
            return AuthResult.Error("Heslo musí mať aspoň 6 znakov.")
        val salt = Passwords.newSalt()
        save(e, salt, Passwords.hash(password, salt))
        return AuthResult.Ok(AuthUser(e, AuthMode.LOCAL_ONLY))
    }

    override fun login(email: String, password: String): AuthResult {
        val e = email.trim().lowercase()
        val (savedEmail, salt, hash) = load()
        if (savedEmail.isBlank()) return AuthResult.Error("Účet ešte neexistuje, najprv sa zaregistruj.")
        if (e != savedEmail || Passwords.hash(password, salt) != hash)
            return AuthResult.Error("Nesprávny email alebo heslo.")
        return AuthResult.Ok(AuthUser(e, AuthMode.LOCAL_ONLY))
    }
}

/** Synchronizácia profilu a nastavení: miestne teraz, Firestore po nastavení. */
interface ProfileSync {
    suspend fun push(email: String, settingsJson: String): Boolean
    suspend fun pull(email: String): String?
}

class LocalProfileSync : ProfileSync {
    private var stored: String? = null
    override suspend fun push(email: String, settingsJson: String): Boolean {
        stored = settingsJson; return true
    }
    override suspend fun pull(email: String): String? = stored
}
