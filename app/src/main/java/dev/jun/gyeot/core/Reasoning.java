package dev.jun.gyeot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Model-specific reasoning options. Account-advertised capabilities take precedence over the documented fallback. */
public final class Reasoning {
    public static final String[] MODEL_FIELDS = {"supported_reasoning_levels", "supported_reasoning_efforts", "supportedReasoningEfforts", "reasoningEfforts",
        "default_reasoning_level", "default_reasoning_effort", "defaultReasoningEffort", "supports_reasoning"};
    private static final List<String> ORDER = List.of("none", "minimal", "low", "medium", "high", "xhigh", "max", "ultra");
    private Reasoning() {}
    /**
     * GPT-6.3 Astra's persistent reasoning (2026-12-11, 준: "6.3은 persistant모드가 추가됐어"): not a depth but up to 24 hours
     * for a turn, tools' waiting included. Offered as one more choice beside the levels of the models that have it; sent as
     * reasoning.experimental.persistent.deadline "24h" with no effort and the hosted clock tool (openai-python's Reasoning
     * type: "set deadline to "24h", enable the clock tool, and omit reasoning.effort"; OpenAiProtocol.request).
     */
    public static final String PERSISTENT = "persistent";
    /** The models that take it: GPT-6.3 Astra and its dated snapshots. */
    public static boolean persistentModel(String id) {
        String family = id == null ? "" : id.toLowerCase(Locale.ROOT).replaceFirst("-\\d{4}-\\d{2}-\\d{2}$", "");
        return family.equals("gpt-6.3-astra");
    }
    /** How deep a level thinks: none 0 … ultra 7 (unknown and the model default -1), for listing them shallow to deep. */
    public static int rank(String effort) { return ORDER.indexOf(effort == null ? "" : effort); }
    /**
     * The level a voice turn asks for (퍼레's voice talk; 준's log 2026-12-11 14:21, "딜레이가 ㄷㄷ": GPT-6-Luna took 2.2 s for two
     * short sentences): the one chosen for the model; when none was (기본), Low where the model offers it and its own default
     * thinks more or is not told (a provider's unsaid default is Medium or more). 준 had 퍼레 on 낮음 before ("…하이드로젠 낮음으로").
     */
    public static String forVoice(Profile p, String chosen) {
        if (p == null) return chosen == null ? "" : chosen;
        String c = p.normalize(chosen == null ? "" : chosen);
        // A spoken turn never thinks for hours: persistent (GPT-6.3 Astra's 24-hour mode) is taken as no choice here.
        if (!c.isEmpty() && !PERSISTENT.equals(c)) return c;
        int d = rank(p.defaultEffort);
        return p.efforts.contains("low") && (d < 0 || d > rank("low")) ? "low" : "";
    }

    public static final class Profile {
        public final List<String> efforts;
        public final String defaultEffort;
        public final boolean advertised, known;
        /** A profile a provider documents for its models (Gemini's thinking levels). */
        public static Profile of(List<String> efforts, String defaultEffort) { return new Profile(efforts, defaultEffort, true, true); }
        private Profile(List<String> efforts, String defaultEffort, boolean advertised, boolean known) {
            this.efforts = List.copyOf(efforts); this.defaultEffort = efforts.contains(defaultEffort) ? defaultEffort : "";
            this.advertised = advertised; this.known = known;
        }
        /** Empty is the saved "model default" choice; resolve it against the advertised default before sending. */
        public String normalize(String effort) { return efforts.contains(effort) ? effort : ""; }
        public String resolve(String effort) { String selected = normalize(effort); return selected.isEmpty() ? defaultEffort : selected; }
        public String[] values() {
            String[] result = new String[efforts.size() + 1]; result[0] = "";
            for (int i = 0; i < efforts.size(); i++) result[i + 1] = efforts.get(i);
            return result;
        }
        /** GPT-specific display names; values and provider capability resolution are unchanged. */
        public String[] gptLabels() {
            String[] values = values(), labels = new String[values.length];
            labels[0] = "모델 기본값" + (defaultEffort.isEmpty() ? "" : " · " + gptLabel(defaultEffort));
            for (int i = 1; i < values.length; i++) labels[i] = gptLabel(values[i]);
            return labels;
        }
        public String[] labels() {
            String[] values = values(), labels = new String[values.length];
            labels[0] = "모델 기본값" + (defaultEffort.isEmpty() ? "" : " · " + label(defaultEffort));
            for (int i = 1; i < values.length; i++) labels[i] = label(values[i]);
            return labels;
        }
    }
    /** Presentation only: Light still sends the provider's low effort, not a speed tier. */
    public static String gptLabel(String effort) { return "low".equals(effort) ? "Light · 낮음" : label(effort); }
    public static String gptShortLabel(String effort) {
        return switch (effort) {
            case "none" -> "끔";
            case "minimal" -> "최소";
            case "low" -> "Light";
            case "medium" -> "Medium";
            case "high" -> "높음";
            case "xhigh" -> "Extra High";
            case "max" -> "Max";
            case "ultra" -> "Ultra";
            case PERSISTENT -> "Persistent";
            default -> "기본";
        };
    }
    /** Claude's own words for its levels, as on claude.ai: 낮음 · 중간 · 높음 · 엑스트라 · 최대. */
    public static String claudeLabel(String effort) {
        return switch (effort) {
            case "low" -> "낮음"; case "medium" -> "중간"; case "high" -> "높음"; case "xhigh" -> "엑스트라"; case "max" -> "최대";
            case "none" -> "끔"; case "minimal" -> "최소"; case "ultra" -> "최고"; default -> "기본";
        };
    }
    public static String label(String effort) {
        return switch (effort) {
            case "none" -> "None · 추론 끄기";
            case "minimal" -> "Minimal · 최소";
            case "low" -> "Low · 낮음";
            case "medium" -> "Medium · 중간";
            case "high" -> "High · 높음";
            case "xhigh" -> "Extra high · 매우 높음";
            case "max" -> "Max · 최대";
            case "ultra" -> "Ultra · 최고";
            case PERSISTENT -> "Persistent · 지속 추론";
            default -> "모델 기본값";
        };
    }
    public static Profile profile(String id, JSONArray models) {
        if (models != null) for (int i = 0; i < models.length(); i++) {
            JSONObject model = models.optJSONObject(i);
            if (model != null && id != null && id.equals(model.optString("id"))) return profile(id, model);
        }
        return profile(id, (JSONObject) null);
    }
    public static Profile profile(String id, JSONObject model) {
        Profile p = levels(id, model);
        // Persistent beside the levels where the model has it (an advertised list rarely names it: it is no level).
        if (!persistentModel(id) || p.efforts.isEmpty() || p.efforts.contains(PERSISTENT)) return p;
        List<String> with = new ArrayList<>(p.efforts); with.add(PERSISTENT);
        return new Profile(with, p.defaultEffort, p.advertised, p.known);
    }
    private static Profile levels(String id, JSONObject model) {
        if (model != null) {
            if (model.has("supports_reasoning") && !model.optBoolean("supports_reasoning", true)) return new Profile(List.of(), "", true, true);
            for (String key : new String[]{"supported_reasoning_levels", "supported_reasoning_efforts", "supportedReasoningEfforts", "reasoningEfforts"}) {
                JSONArray levels = model.optJSONArray(key);
                if (levels == null) continue;
                List<String> supported = new ArrayList<>();
                for (int i = 0; i < levels.length(); i++) {
                    JSONObject level = levels.optJSONObject(i);
                    String value = level == null ? levels.optString(i) : level.optString("effort", level.optString("reasoningEffort", level.optString("reasoning_effort")));
                    if (ORDER.contains(value) && !supported.contains(value)) supported.add(value);
                }
                supported.sort(java.util.Comparator.comparingInt(ORDER::indexOf));
                String fallback = model.optString("default_reasoning_level", model.optString("default_reasoning_effort", model.optString("defaultReasoningEffort")));
                return new Profile(supported, fallback, true, true);
            }
        }
        // Official model pages checked 2026-10-22. Match exact families/snapshots, never guess capabilities for future models.
        String family = id == null ? "" : id.toLowerCase(Locale.ROOT).replaceFirst("-\\d{4}-\\d{2}-\\d{2}$", "");
        Profile fallback = switch (family) {
            // GPT-6.2 Astra and Sol: their model pages say only that none is rejected, so each keeps the levels of the model it follows.
            // GPT-6.3 Astra (2026-12-11) follows 6.2 Astra; advertised levels still win.
            case "gpt-6-astra", "gpt-6.2-astra", "gpt-6.3-astra" -> fallback("", "low", "medium", "high", "xhigh", "max");
            case "gpt-6.1-sol", "gpt-6.2-sol" -> fallback("medium", "low", "medium", "high", "xhigh", "max");
            case "gpt-6.1-terra" -> fallback("medium", "none", "low", "medium", "high", "xhigh", "max"); // API model page, 2026-10-27; advertised levels still win.
            case "gpt-6-sol", "gpt-6-luna", "gpt-5.6", "gpt-5.6-sol", "gpt-5.6-terra", "gpt-5.6-luna" -> fallback("medium", "none", "low", "medium", "high", "xhigh", "max");
            case "gpt-5.5" -> fallback("medium", "none", "low", "medium", "high", "xhigh");
            case "gpt-5.4", "gpt-5.4-mini", "gpt-5.4-nano", "gpt-5.2" -> fallback("none", "none", "low", "medium", "high", "xhigh");
            case "gpt-5.4-pro", "gpt-5.2-pro" -> fallback("medium", "medium", "high", "xhigh");
            case "gpt-5.3-codex", "gpt-5.2-codex", "gpt-5.1-codex-max" -> fallback("", "low", "medium", "high", "xhigh");
            case "gpt-5.1" -> fallback("none", "none", "low", "medium", "high");
            case "gpt-5", "gpt-5-mini", "gpt-5-nano" -> fallback("medium", "minimal", "low", "medium", "high");
            case "o1", "o3", "o3-mini", "o4-mini" -> fallback("medium", "low", "medium", "high");
            case "gpt-4.1", "gpt-4.1-mini", "gpt-4.1-nano", "gpt-4o", "gpt-4o-mini" -> new Profile(List.of(), "", false, true);
            default -> new Profile(List.of(), "", false, false);
        };
        // A catalog may advertise a default without repeating the whole capability list.
        if (model != null) {
            String advertisedDefault = model.optString("default_reasoning_level", model.optString("default_reasoning_effort", model.optString("defaultReasoningEffort")));
            if (fallback.efforts.contains(advertisedDefault)) return new Profile(fallback.efforts, advertisedDefault, true, true);
            if (!fallback.known && ORDER.contains(advertisedDefault)) return new Profile(List.of(advertisedDefault), advertisedDefault, true, true);
        }
        return fallback;
    }
    private static Profile fallback(String defaultEffort, String... levels) { return new Profile(List.of(levels), defaultEffort, false, true); }

    /** Persisted independently by model; the old global value migrates only to the model selected at upgrade time. */
    public static final class Selections {
        private final JSONObject values;
        public Selections(String stored) {
            JSONObject parsed;
            try { parsed = new JSONObject(stored == null ? "{}" : stored); } catch (Exception e) { parsed = new JSONObject(); }
            values = parsed;
        }
        public String get(String model, Profile profile) { return profile.normalize(values.optString(model)); }
        public void set(String model, String effort, Profile profile) {
            if (model == null || model.isBlank() || effort == null || (!effort.isEmpty() && !profile.efforts.contains(effort))) throw new IllegalArgumentException("이 모델이 지원하는 생각 깊이를 골라 주세요.");
            try { values.put(model, effort); } catch (Exception e) { throw new IllegalStateException(e); }
        }
        public void migrate(String model, String legacy, Profile profile) {
            if (model != null && !model.isBlank() && !values.has(model)) set(model, profile.normalize(legacy), profile);
        }
        public String serialize() { return values.toString(); }
    }
    /** What an answer says when the model refused the level chosen and answered at its own. */
    public static final String DEFAULT = "이 모델이 고른 생각 깊이를 받지 않아 모델 기본값으로 답했어요.";
    /**
     * The provider refused the selected effort (a level the model or connection does not take) before doing any work. The
     * caller sends the request once more without the level, at the model's own default, and says so under the answer
     * (DEFAULT), rather than failing the answer for an optional setting (준: "제약덩어리 앱"); the saved choice is not changed.
     */
    public static boolean rejected(int status, JSONObject body) {
        if (status != 400 && status != 422) return false;
        JSONObject error = body.optJSONObject("error"); if (error == null) error = body;
        String param = error.optString("param"), message = OpenAiProtocol.message(body, "").toLowerCase(Locale.ROOT);
        return param.equals("reasoning.effort") || param.equals("reasoning_effort") || param.equals("reasoning") || param.startsWith("reasoning.experimental")
            || message.contains("reasoning_effort") || message.contains("reasoning.effort") || (message.contains("reasoning") && message.contains("effort"))
            // Persistent refused (a connection or plan without it, or its clock tool): the model's default, said under the answer.
            || message.contains("persistent") || message.contains("reasoning.experimental") || message.matches("(?s).*\\bclock\\b.*");
    }
    /** A level at most 낮음 (low) when the model takes low; a lighter one (none, minimal, low) as it is. Plain Java. */
    public static String atMostLow(String chosen, List<String> levels) {
        if (chosen == null || chosen.isEmpty() || levels == null || !levels.contains("low")) return chosen;
        return List.of("none", "minimal", "low").contains(chosen) ? chosen : "low";
    }
}
