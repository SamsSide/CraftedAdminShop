package net.samsside.craftedadminshop.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders configured strings that may mix legacy colour codes with MiniMessage tags.
 *
 * <p>Legacy codes are rewritten into equivalent MiniMessage tags first, so a single line may
 * contain both {@code &c} and {@code <gold>} and behave as the author expects.
 */
public final class TextUtil {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    /** {@code &x&R&R&G&G&B&B} - the spigot-style expanded hex form. Must be rewritten first. */
    private static final Pattern EXPANDED_HEX = Pattern.compile("(?i)&x((?:&[0-9a-f]){6})");

    /** {@code &#RRGGBB} - the compact hex form. */
    private static final Pattern COMPACT_HEX = Pattern.compile("(?i)&#([0-9a-f]{6})");

    private static final Map<Character, String> LEGACY_TAGS = Map.ofEntries(
            Map.entry('0', "black"), Map.entry('1', "dark_blue"), Map.entry('2', "dark_green"),
            Map.entry('3', "dark_aqua"), Map.entry('4', "dark_red"), Map.entry('5', "dark_purple"),
            Map.entry('6', "gold"), Map.entry('7', "gray"), Map.entry('8', "dark_gray"),
            Map.entry('9', "blue"), Map.entry('a', "green"), Map.entry('b', "aqua"),
            Map.entry('c', "red"), Map.entry('d', "light_purple"), Map.entry('e', "yellow"),
            Map.entry('f', "white"), Map.entry('k', "obfuscated"), Map.entry('l', "bold"),
            Map.entry('m', "strikethrough"), Map.entry('n', "underlined"), Map.entry('o', "italic"),
            Map.entry('r', "reset"));

    private TextUtil() {
    }

    public static Component render(String raw) {
        return MINI_MESSAGE.deserialize(toMiniMessage(raw));
    }

    /**
     * As {@link #render(String)}, with placeholder tags. Player-supplied values must be passed as
     * {@code Placeholder.unparsed}, never parsed, so they cannot inject tags.
     */
    public static Component render(String raw, TagResolver... resolvers) {
        return MINI_MESSAGE.deserialize(toMiniMessage(raw), resolvers);
    }

    static String toMiniMessage(String raw) {
        String normalised = raw.replace('§', '&');
        return rewriteCodes(rewriteCompactHex(rewriteExpandedHex(normalised)));
    }

    private static String rewriteExpandedHex(String input) {
        Matcher matcher = EXPANDED_HEX.matcher(input);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String hex = matcher.group(1).replace("&", "").toLowerCase(Locale.ROOT);
            matcher.appendReplacement(out, Matcher.quoteReplacement("<#" + hex + ">"));
        }
        return matcher.appendTail(out).toString();
    }

    private static String rewriteCompactHex(String input) {
        Matcher matcher = COMPACT_HEX.matcher(input);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String hex = matcher.group(1).toLowerCase(Locale.ROOT);
            matcher.appendReplacement(out, Matcher.quoteReplacement("<#" + hex + ">"));
        }
        return matcher.appendTail(out).toString();
    }

    private static String rewriteCodes(String input) {
        StringBuilder out = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char current = input.charAt(i);
            if (current != '&' || i + 1 >= input.length()) {
                out.append(current);
                continue;
            }
            String tag = LEGACY_TAGS.get(Character.toLowerCase(input.charAt(i + 1)));
            if (tag == null) {
                out.append(current);
                continue;
            }
            out.append('<').append(tag).append('>');
            i++;
        }
        return out.toString();
    }
}
