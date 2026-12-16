package com.vara.blockreset;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses times like "90", "30m", "1h30m", "2d 4h" into seconds, and formats seconds back. */
public final class TimeParser {

    private static final Pattern FULL = Pattern.compile("^(\\d+[dhms])+$");
    private static final Pattern PART = Pattern.compile("(\\d+)([dhms])");

    private TimeParser() {
    }

    /** @return seconds, or -1 if the text is not a valid time */
    public static long parseSeconds(String input) {
        if (input == null) return -1;
        String s = input.toLowerCase(Locale.ROOT).replace(" ", "");
        if (s.isEmpty()) return -1;
        try {
            if (s.chars().allMatch(Character::isDigit)) return Long.parseLong(s);
            if (!FULL.matcher(s).matches()) return -1;
            long total = 0;
            Matcher m = PART.matcher(s);
            while (m.find()) {
                long v = Long.parseLong(m.group(1));
                total += switch (m.group(2)) {
                    case "d" -> v * 86400;
                    case "h" -> v * 3600;
                    case "m" -> v * 60;
                    default -> v;
                };
            }
            return total;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static String format(long seconds) {
        if (seconds <= 0) return "0s";
        long d = seconds / 86400, h = (seconds % 86400) / 3600, m = (seconds % 3600) / 60, s = seconds % 60;
        StringBuilder sb = new StringBuilder();
        if (d > 0) sb.append(d).append("d ");
        if (h > 0) sb.append(h).append("h ");
        if (m > 0) sb.append(m).append("m ");
        if (s > 0) sb.append(s).append("s");
        return sb.toString().trim();
    }
}
