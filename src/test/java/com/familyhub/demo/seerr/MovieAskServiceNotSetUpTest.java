package com.familyhub.demo.seerr;

import com.familyhub.demo.config.SeerrProperties;
import com.familyhub.demo.dto.MovieAskDtos.AskRequest;
import com.familyhub.demo.exception.ServiceUnavailableException;
import com.familyhub.demo.model.Family;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Before Seerr's address and key are both set, asking is off: the wall hides it, and every
 * call that would reach Seerr says so (503) instead of failing somewhere inside.
 */
class MovieAskServiceNotSetUpTest {

    private static MovieAskService service(String url, String key) {
        SeerrProperties properties = new SeerrProperties();
        properties.setUrl(url);
        properties.setApiKey(key);
        // Nothing past the "is it set up" check may be reached, so the rest stay null.
        return new MovieAskService(null, properties, null, null, null, null, null, Clock.systemUTC());
    }

    @Test
    void isOffUntilBothAreSet() {
        assertThat(service("", "").enabled()).isFalse();
        assertThat(service("http://seerr.test:5055", "").enabled()).isFalse();
        assertThat(service("", "seerr-key").enabled()).isFalse();
        assertThat(service("http://seerr.test:5055", "seerr-key").enabled()).isTrue();
    }

    @Test
    void searchingAskingAndDecidingSayItIsNotSetUp() {
        MovieAskService off = service("http://seerr.test:5055", " ");
        Family family = new Family();
        assertThatThrownBy(() -> off.search("elf")).isInstanceOf(ServiceUnavailableException.class)
                .hasMessage("Asking for movies is not set up.");
        assertThatThrownBy(() -> off.ask(family, new AskRequest(20, "Elf", 2003, null), null))
                .isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(() -> off.approve(family, UUID.randomUUID(), "pp_x"))
                .isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(() -> off.decline(family, UUID.randomUUID(), "pp_x"))
                .isInstanceOf(ServiceUnavailableException.class);
    }
}
