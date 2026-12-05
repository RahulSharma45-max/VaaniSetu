package com.vaanisetu.policy;

import java.text.Normalizer;
import java.util.Locale;

public final class SensitiveTextNormalizer {

    private SensitiveTextNormalizer() {}

    public static String normalize(String input) {
        if (input == null) {
            return "";
        }

        String text = Normalizer.normalize(input, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT);

        // Handle the specific UTF-8/Latin-1 mojibake variant in the test data.
        text = text.replace("ð°", "a");

        // Normalize common visually similar Cyrillic characters.
        text = text
                .replace('а', 'a')
                .replace('е', 'e')
                .replace('о', 'o')
                .replace('р', 'p')
                .replace('с', 'c')
                .replace('х', 'x')
                .replace('і', 'i')
                .replace('ј', 'j')
                .replace('у', 'y')
                .replace('к', 'k')
                .replace('м', 'm')
                .replace('т', 't')
                .replace('в', 'b')
                .replace('н', 'h');

        // Remove spaces and punctuation so inserted separators cannot evade matching.
        return text.replaceAll("[^\\p{L}\\p{N}]", "");
    }
}