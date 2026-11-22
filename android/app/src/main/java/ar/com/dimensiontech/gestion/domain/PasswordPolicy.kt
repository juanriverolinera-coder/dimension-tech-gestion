package ar.com.dimensiontech.gestion.domain

object PasswordPolicy {
    fun isValid(password: String): Boolean =
        password.length in 12..128 &&
            password.any(Char::isUpperCase) &&
            password.any(Char::isLowerCase) &&
            password.any(Char::isDigit)
}
