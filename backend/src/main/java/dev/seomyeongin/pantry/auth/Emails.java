package dev.seomyeongin.pantry.auth;

import java.util.Locale;

final class Emails {
    private Emails() {}

    static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
