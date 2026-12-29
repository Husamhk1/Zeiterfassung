package timesheet.auth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PasswordHasherTest {

    @Test
    void richtigesPasswortPasst() {
        String hash = PasswordHasher.hash("geheim123");
        assertTrue(PasswordHasher.matches("geheim123", hash));
    }

    @Test
    void falschesPasswortPasstNicht() {
        String hash = PasswordHasher.hash("geheim123");
        assertFalse(PasswordHasher.matches("geheim124", hash));
        assertFalse(PasswordHasher.matches("", hash));
        assertFalse(PasswordHasher.matches(null, hash));
    }

    @Test
    void gleichesPasswortErgibtUnterschiedlicheHashes() {
        // Zufälliges Salt: gleiche Passwörter sind in der DB nicht erkennbar
        assertFalse(PasswordHasher.hash("geheim123").equals(PasswordHasher.hash("geheim123")));
    }

    @Test
    void passwortWirdNichtImKlartextGespeichert() {
        assertFalse(PasswordHasher.hash("geheim123").contains("geheim123"));
    }

    @Test
    void kaputterHashWirdAbgelehnt() {
        assertFalse(PasswordHasher.matches("geheim123", "kein-hash"));
        assertFalse(PasswordHasher.matches("geheim123", "pbkdf2$abc$xyz$123"));
    }
}
