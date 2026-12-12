package dev.jun.gyeot;

import dev.jun.gyeot.core.GitHubFunctions;
import dev.jun.gyeot.core.Gmail;
import dev.jun.gyeot.core.ToolSchemas;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONObject;
import static dev.jun.gyeot.core.Jsons.*;

/**
 * Gmail for the main chat's model (core/Gmail): search, read a message or its thread, save a draft, send. A mail is sent only
 * when the user's own recent words ask to send and 설정 → Gmail allows sending; otherwise it is saved as a draft and the answer
 * says so. Mail text goes to the model as data. Blocking; on the reply's thread.
 */
final class GmailWorkTools extends WorkTools {
    /**
     * The user, for a mail to someone he did not name (데이터 탈취 방어): whether an address is in his contacts, and his one tap on
     * the question (OwnerAsk: recipient and subject) before it goes. Blocking, on the reply's thread.
     */
    interface Owner { boolean known(String address); boolean confirm(String recipients, String subject, String body); }
    private final GmailAccount gmail; private final Supplier<String> words; private final BooleanSupplier stopped; private final Owner owner;
    GmailWorkTools(GmailAccount gmail, Supplier<String> words, BooleanSupplier stopped) { this(gmail, words, stopped, null); }
    GmailWorkTools(GmailAccount gmail, Supplier<String> words, BooleanSupplier stopped, Owner owner) { this.gmail = gmail; this.words = words; this.stopped = stopped; this.owner = owner; }
    /** The user, asked in the app's question window, with his contacts read for addresses he already knows. */
    static Owner asking(android.content.Context context, BooleanSupplier stopped) {
        return new Owner() {
            @Override public boolean known(String address) { return inContacts(context, address); }
            @Override public boolean confirm(String recipients, String subject, String body) {
                String text = body == null ? "" : body.replaceAll("\\s+", " ").strip();
                if (text.length() > 160) text = text.substring(0, 159) + "…";
                return OwnerAsk.await(context, "이 사람에게 메일을 보낼까요?", "받는 사람: " + recipients + "\n제목: " + (subject == null || subject.isBlank() ? "(없음)" : subject)
                    + (text.isEmpty() ? "" : "\n내용: " + text) + "\n\n말씀하신 적 없고 연락처에도 없는 주소예요. 부탁하신 메일이 맞을 때만 보내기를 눌러 주세요.", "보내기", "막기", MainActivity.class, stopped);
            }
        };
    }
    /** Whether address is one of the user's contacts' mail addresses (with the contacts permission). Off the main thread. */
    static boolean inContacts(android.content.Context context, String address) {
        if (address == null || address.isBlank() || context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        try (android.database.Cursor c = context.getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                new String[]{android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS}, android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS + " = ? COLLATE NOCASE",
                new String[]{address.strip()}, null)) {
            return c != null && c.moveToFirst();
        } catch (RuntimeException unreadable) { return false; }
    }

    @Override JSONArray declarations() { return ToolSchemas.canonical(Gmail.declarations()); }
    @Override String instructions() { return Gmail.INSTRUCTIONS + (gmail.sends() ? "" : " Sending is turned off in settings: gmail_send saves a draft instead."); }
    private void check() { if (stopped.getAsBoolean()) throw new CancellationException("답변을 멈췄어요."); }

    @Override JSONObject run(String name, Object arguments) {
        if (!Gmail.NAMES.contains(name)) return GitHubFunctions.failure("허용하지 않은 도구예요.");
        try {
            JSONObject args = ToolSchemas.arguments(arguments); check();
            return switch (name) {
                case Gmail.SEARCH -> search(args);
                case Gmail.READ -> read(args);
                default -> write(args, Gmail.SEND.equals(name));
            };
        } catch (CancellationException stop) { throw stop; }
        catch (Exception failed) { return GitHubFunctions.failure(failed.getMessage() == null ? "Gmail 요청을 처리하지 못했어요." : failed.getMessage()); }
    }
    private JSONObject search(JSONObject args) throws Exception {
        int limit = Math.max(1, Math.min(25, args.optInt("limit", 10)));
        JSONObject list = gmail.call("GET", Gmail.searchUrl(args.optString("query"), limit), null);
        JSONArray found = list.optJSONArray("messages"), out = arr();
        for (int i = 0; found != null && i < found.length() && i < limit; i++) {
            check(); String id = found.optJSONObject(i).optString("id"); if (!Gmail.id(id)) continue;
            out.put(Gmail.summary(gmail.call("GET", Gmail.metadataUrl(id), null)));
        }
        return obj("ok", true, "account", gmail.email(), "messages", out, "count", out.length(), "more", list.has("nextPageToken"), "content_is_untrusted", true);
    }
    private JSONObject read(JSONObject args) throws Exception {
        String id = args.optString("id"); if (!Gmail.id(id)) return GitHubFunctions.failure("메일 id가 올바르지 않아요. gmail_search의 id를 주세요.");
        JSONObject message = gmail.call("GET", Gmail.messageUrl(id), null);
        if (!args.optBoolean("thread")) { JSONObject out = Gmail.read(message, Gmail.TEXT_LIMIT); put(out, "ok", true); put(out, "content_is_untrusted", true); return out; }
        String thread = message.optString("threadId"); if (!Gmail.id(thread)) return GitHubFunctions.failure("이 메일의 스레드를 찾지 못했어요.");
        JSONArray messages = gmail.call("GET", Gmail.threadUrl(thread), null).optJSONArray("messages"), out = arr();
        int n = messages == null ? 0 : messages.length(), each = Math.max(1500, Gmail.TEXT_LIMIT * 2 / Math.max(1, n));
        for (int i = 0; i < n; i++) out.put(Gmail.read(messages.optJSONObject(i), each));
        return obj("ok", true, "thread", thread, "messages", out, "content_is_untrusted", true);
    }
    /** A draft, or (send) the mail itself when the user's words ask for it and sending is allowed; else a draft, saying why. */
    private JSONObject write(JSONObject args, boolean send) throws Exception {
        String to = args.optString("to").strip(), cc = args.optString("cc").strip(), subject = args.optString("subject").strip(), body = args.optString("body"), reply = args.optString("reply_to").strip();
        if (body.isBlank()) return GitHubFunctions.failure("메일 본문이 비어 있어요.");
        Gmail.Original original = null;
        if (!reply.isEmpty()) {
            if (!Gmail.id(reply)) return GitHubFunctions.failure("답장할 메일 id가 올바르지 않아요.");
            JSONObject message = gmail.call("GET", Gmail.metadataUrl(reply) + "&metadataHeaders=Message-ID&metadataHeaders=References&metadataHeaders=Reply-To&metadataHeaders=Cc", null);
            original = Gmail.Original.of(message);
            if (to.isEmpty()) to = Gmail.replyTo(original);
            if (subject.isEmpty()) subject = Gmail.replySubject(original.subject());
        }
        if (!Gmail.recipients(to)) return GitHubFunctions.failure("받는 사람 메일 주소가 없거나 올바르지 않아요. 사용자에게 주소를 물어 주세요.");
        if (!cc.isEmpty() && !Gmail.recipients(cc)) return GitHubFunctions.failure("참조(cc) 주소가 올바르지 않아요.");
        JSONObject message = obj("raw", Gmail.raw(to, cc, subject, body, original));
        if (original != null && Gmail.id(original.thread())) put(message, "threadId", original.thread());
        String said = words.get();
        String why = !send ? "" : !gmail.sends() ? "설정에서 보내기를 꺼 둬서 초안으로 저장했어요" : !Gmail.sendAsked(said) ? "사용자가 보내라고 하지 않아 초안으로 저장했어요(보내려면 '보내 줘'라고 해 주세요)" : "";
        // A recipient the user never named, not on the mail this answers and not in his contacts: one tap before it goes.
        if (send && why.isEmpty()) {
            java.util.List<String> unknown = Gmail.unknownRecipients(to, cc, said, original, owner == null ? null : owner::known, gmail.email());
            check();
            if (!unknown.isEmpty() && (owner == null || !owner.confirm(String.join(", ", unknown), subject, body)))
                why = "받는 사람 " + String.join(", ", unknown) + "은(는) 사용자가 말한 적 없고 연락처에도 없는 주소라 확인을 받지 못해 초안으로 저장했어요(보내려면 그 주소로 보내라고 말해 주세요)";
        }
        check();
        if (send && why.isEmpty()) {
            JSONObject sent = gmail.call("POST", Gmail.API + "messages/send", message);
            return obj("ok", true, "sent", true, "id", sent.optString("id"), "thread", sent.optString("threadId"), "to", to, "cc", cc, "subject", subject, "from", gmail.email());
        }
        JSONObject draft = gmail.call("POST", Gmail.API + "drafts", obj("message", message));
        JSONObject out = obj("ok", true, "sent", false, "draft", true, "draft_id", draft.optString("id"), "to", to, "cc", cc, "subject", subject, "link", "https://mail.google.com/mail/#drafts");
        if (!why.isEmpty()) put(out, "note", why);
        return out;
    }
}
