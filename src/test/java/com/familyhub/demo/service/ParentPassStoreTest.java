package com.familyhub.demo.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** The short-lived pass a parent gets for unlocking with their PIN or app code. */
class ParentPassStoreTest {
    private static final Instant NOW = Instant.parse("2026-12-01T18:00:00Z");
    private static final UUID FAMILY = UUID.randomUUID();
    private static final UUID OTHER_FAMILY = UUID.randomUUID();
    private static final UUID MOM = UUID.randomUUID();
    private static final UUID DAD = UUID.randomUUID();

    private final AtomicReference<Instant> now = new AtomicReference<>(NOW);
    private final Clock clock = new Clock() {
        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    };
    private final ParentPassStore store = new ParentPassStore(clock);

    @Test
    void aPassNamesItsParentUntilItEndsFiveMinutesLater() {
        ParentPassStore.Pass pass = store.issue(FAMILY, MOM);

        assertThat(pass.token()).startsWith(ParentPassStore.PREFIX);
        assertThat(pass.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
        assertThat(store.find(FAMILY, pass.token()).map(ParentPassStore.Pass::memberId)).hasValue(MOM);

        now.set(NOW.plus(Duration.ofMinutes(5)).minusSeconds(1));
        assertThat(store.find(FAMILY, pass.token()).map(ParentPassStore.Pass::memberId)).hasValue(MOM);

        now.set(NOW.plus(Duration.ofMinutes(5)));
        assertThat(store.find(FAMILY, pass.token()).map(ParentPassStore.Pass::memberId)).isEmpty();
    }

    @Test
    void usingAPassDoesNotMakeItLastLonger() {
        ParentPassStore.Pass pass = store.issue(FAMILY, MOM);

        now.set(NOW.plus(Duration.ofMinutes(4)));
        assertThat(store.find(FAMILY, pass.token()).map(ParentPassStore.Pass::memberId)).hasValue(MOM);

        now.set(NOW.plus(Duration.ofMinutes(5)));
        assertThat(store.find(FAMILY, pass.token()).map(ParentPassStore.Pass::memberId)).isEmpty();
    }

    @Test
    void anotherFamilyCannotUseIt() {
        ParentPassStore.Pass pass = store.issue(FAMILY, MOM);

        assertThat(store.find(OTHER_FAMILY, pass.token())).isEmpty();
    }

    @Test
    void anUnknownTokenNamesNobody() {
        assertThat(store.find(FAMILY, ParentPassStore.PREFIX + "made-up")).isEmpty();
        assertThat(store.find(FAMILY, null)).isEmpty();
    }

    @Test
    void revokingAParentEndsOnlyTheirPasses() {
        ParentPassStore.Pass mom = store.issue(FAMILY, MOM);
        ParentPassStore.Pass dad = store.issue(FAMILY, DAD);

        store.revoke(MOM);

        assertThat(store.find(FAMILY, mom.token())).isEmpty();
        assertThat(store.find(FAMILY, dad.token()).map(ParentPassStore.Pass::memberId)).hasValue(DAD);
    }

    @Test
    void eachPassIsDifferent() {
        assertThat(store.issue(FAMILY, MOM).token()).isNotEqualTo(store.issue(FAMILY, MOM).token());
    }

    @Test
    void endedPassesAreDroppedFromMemoryWhenNewOnesAreIssued() {
        store.issue(FAMILY, MOM);
        now.set(NOW.plus(Duration.ofMinutes(6)));

        store.issue(FAMILY, DAD);

        assertThat(store.size()).isEqualTo(1);
    }
}
