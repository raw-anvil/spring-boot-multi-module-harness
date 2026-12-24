package com.rawanvil.harness.partner.infra;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.stream.Stream;

final class PartnerBoundaryEntity {
    int count(int a, int b, int c) {
        int total = a;
        total += b;
        total += c;
        total++;
        return total;
    }

    int choose(int value) {
        if (value < 0) {
            return -1;
        }
        if (value == 0) {
            return 0;
        }
        return 1;
    }

    Optional<String> first(Stream<String> input) {
        return input.distinct().sorted().limit(3).findFirst();
    }

    Instant timestamp(Clock clock) {
        return Instant.now(clock);
    }

    int parse(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException failure) {
            return 0;
        }
    }
}
