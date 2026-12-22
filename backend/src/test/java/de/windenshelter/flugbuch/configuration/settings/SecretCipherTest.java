package de.windenshelter.flugbuch.configuration.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class SecretCipherTest {

    @Test
    void roundTrip_withRandomIv() {
        SecretCipher cipher = new SecretCipher("some key");

        String a = cipher.encrypt("geheim");
        String b = cipher.encrypt("geheim");

        assertThat(a).startsWith("v1:").doesNotContain("geheim").isNotEqualTo(b);
        assertThat(cipher.decrypt(a)).isEqualTo("geheim");
        assertThat(cipher.isAvailable()).isTrue();
    }

    @Test
    void wrongKey_cannotDecrypt() {
        String stored = new SecretCipher("key-1").encrypt("geheim");

        assertThatThrownBy(() -> new SecretCipher("key-2").decrypt(stored))
                .hasMessageContaining("SETTINGS_ENCRYPTION_KEY");
        assertThatThrownBy(() -> new SecretCipher("key-1").decrypt("plain"))
                .hasMessageContaining("unknown format");
    }

    @Test
    void withoutKey_nothingIsEncrypted() {
        SecretCipher cipher = new SecretCipher(" ");

        assertThat(cipher.isAvailable()).isFalse();
        assertThatThrownBy(() -> cipher.encrypt("x")).hasMessageContaining("not set");
    }
}
