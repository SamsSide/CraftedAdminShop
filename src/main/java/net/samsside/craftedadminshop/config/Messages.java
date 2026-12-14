package net.samsside.craftedadminshop.config;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.samsside.craftedadminshop.util.TextUtil;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders {@code messages.yml}. Every player- and staff-visible chat string goes through here.
 *
 * <p>Lookup order for a key: the {@code bedrock.<key>} override (Bedrock viewers only), the admin's value,
 * the copy bundled in the jar, then the key itself. A missing key therefore never yields null. An empty
 * string switches a message off: {@link #render} gives {@link Component#empty()} and {@link #send} sends
 * nothing.
 *
 * <p>{@code <prefix>} is available in every message (rendered from the {@code prefix} key). Callers add
 * their own placeholders as {@link TagResolver}s; player-supplied text must be
 * {@code Placeholder.unparsed(...)}.
 */
public final class Messages {

    private static final String PREFIX_KEY = "prefix";
    private static final String BEDROCK_ROOT = "bedrock.";

    private final YamlConfiguration active;
    private final YamlConfiguration bundled;
    private final Component prefix;

    /**
     * @param active  the admin's merged messages.yml
     * @param bundled the pristine copy from the jar (fallback for keys the admin's file lacks)
     */
    public Messages(YamlConfiguration active, YamlConfiguration bundled) {
        this.active = active;
        this.bundled = bundled;
        this.prefix = TextUtil.render(rawText(PREFIX_KEY, false));
    }

    /** The configured text of {@code key}: a list is joined with newlines. Never null. */
    public String raw(String key, boolean bedrock) {
        return rawText(key, bedrock);
    }

    /** True when the key resolves to a non-empty message (an empty string means "off"). */
    public boolean isEnabled(String key, boolean bedrock) {
        return !rawText(key, bedrock).isEmpty();
    }

    /** The message as a Component. Empty string (off) gives {@link Component#empty()}. */
    public Component render(String key, boolean bedrock, TagResolver... resolvers) {
        String raw = rawText(key, bedrock);
        if (raw.isEmpty()) {
            return Component.empty();
        }
        return TextUtil.render(raw, withPrefix(resolvers));
    }

    /** A list-valued key (for example lore) as one Component per line. */
    public List<Component> renderList(String key, boolean bedrock, TagResolver... resolvers) {
        List<String> lines = rawList(key, bedrock);
        List<Component> out = new ArrayList<>(lines.size());
        TagResolver[] all = withPrefix(resolvers);
        for (String line : lines) {
            out.add(TextUtil.render(line, all));
        }
        return out;
    }

    /** The message as plain text (no colours), for logs and the console. */
    public String plain(String key, boolean bedrock, TagResolver... resolvers) {
        return PlainTextComponentSerializer.plainText().serialize(render(key, bedrock, resolvers));
    }

    /** Sends the message; nothing is sent when it is switched off. */
    public void send(Audience to, String key, boolean bedrock, TagResolver... resolvers) {
        if (isEnabled(key, bedrock)) {
            to.sendMessage(render(key, bedrock, resolvers));
        }
    }

    private TagResolver[] withPrefix(TagResolver[] resolvers) {
        TagResolver[] all = new TagResolver[resolvers.length + 1];
        System.arraycopy(resolvers, 0, all, 0, resolvers.length);
        all[resolvers.length] = Placeholder.component("prefix", prefix);
        return all;
    }

    private String rawText(String key, boolean bedrock) {
        List<String> lines = rawList(key, bedrock);
        return lines.size() == 1 ? lines.get(0) : String.join("\n", lines);
    }

    private List<String> rawList(String key, boolean bedrock) {
        if (bedrock) {
            List<String> override = lookup(active, BEDROCK_ROOT + key);
            if (override != null) {
                return override;
            }
        }
        List<String> mine = lookup(active, key);
        if (mine != null) {
            return mine;
        }
        List<String> fallback = lookup(bundled, key);
        return fallback != null ? fallback : List.of(key);
    }

    /** The value at {@code key} as lines, or null when absent. An empty string is a valid (off) value. */
    private static List<String> lookup(YamlConfiguration yaml, String key) {
        if (yaml.isList(key)) {
            return yaml.getStringList(key);
        }
        if (yaml.isString(key)) {
            return List.of(yaml.getString(key, ""));
        }
        return null;
    }
}
