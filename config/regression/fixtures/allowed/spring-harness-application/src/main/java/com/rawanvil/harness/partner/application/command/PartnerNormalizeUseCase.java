package com.rawanvil.harness.partner.application.command;

import java.util.List;

class PartnerNormalizeUseCase {
    public List<String> execute(List<String> names) {
        return names.stream().map(this::normalize).toList();
    }

    private String normalize(String name) {
        var input = java.util.Optional.of(name);
        return input.orElseThrow().strip();
    }

    private int boundary(int a, int b, int c, int d) {
        int sum = a;
        sum += b;
        sum += c;
        sum += d;
        if (a > 0 && b > 0) {
            if (c > 0 && d > 0) {
                sum++;
            }
        }
        sum++;
        sum++;
        return sum;
    }
}
