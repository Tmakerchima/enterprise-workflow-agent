package com.ewa.document.parser;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PeriodExtractor {

    private static final Pattern YEAR_MONTH_SEP = Pattern.compile("(20\\d{2})[-/\\.年](1[0-2]|0?[1-9])(?!\\d)(?:月)?");
    private static final Pattern YEAR_MONTH_COMPACT = Pattern.compile("(?<!\\d)(20\\d{2})(1[0-2]|0[1-9])(?!\\d)");

    private PeriodExtractor() {
    }

    public static String extractPeriod(String... texts) {
        if (texts == null) {
            return null;
        }
        for (String text : texts) {
            if (text == null || text.isBlank()) {
                continue;
            }
            Matcher sep = YEAR_MONTH_SEP.matcher(text);
            if (sep.find()) {
                int year = Integer.parseInt(sep.group(1));
                int month = Integer.parseInt(sep.group(2));
                if (year >= 2020 && year <= 2035) {
                    return String.format("%04d-%02d", year, month);
                }
            }
            Matcher compact = YEAR_MONTH_COMPACT.matcher(text);
            if (compact.find()) {
                int year = Integer.parseInt(compact.group(1));
                int month = Integer.parseInt(compact.group(2));
                if (year >= 2020 && year <= 2035) {
                    return String.format("%04d-%02d", year, month);
                }
            }
        }
        return null;
    }
}
