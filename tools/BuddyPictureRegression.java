package dev.jun.gyeot.core;

import java.util.List;

/** 퍼레와 대화's photo (core/BuddyPicture): which AIs are asked, in what order, and what the page may show as a thumbnail. */
public final class BuddyPictureRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }
    public static void main(String[] args) {
        // 퍼레's own quick brains and Antigravity see no photos.
        check(!BuddyPicture.sees(WorkBook.GROQ) && !BuddyPicture.sees(WorkBook.ANTIGRAVITY) && !BuddyPicture.sees(""), "Groq, Antigravity, none");
        check(BuddyPicture.sees(WorkBook.CHATGPT) && BuddyPicture.sees(WorkBook.CLAUDE) && BuddyPicture.sees(WorkBook.GEMINI) && BuddyPicture.sees(WorkBook.GROK) && BuddyPicture.sees(WorkBook.NIM), "the five that take a photo part");
        // Nothing chosen that sees: the free and subscription ones, ChatGPT then Grok; never a paid key or NVIDIA's quick model on its own.
        check(BuddyPicture.order("", WorkBook.GROQ).equals(List.of(WorkBook.CHATGPT, WorkBook.GROK)), "default: " + BuddyPicture.order("", WorkBook.GROQ));
        // The AI chosen for 퍼레 first, then the main chat's, each once.
        check(BuddyPicture.order(WorkBook.CLAUDE, WorkBook.GEMINI).equals(List.of(WorkBook.CLAUDE, WorkBook.GEMINI, WorkBook.CHATGPT, WorkBook.GROK)), "chosen first: " + BuddyPicture.order(WorkBook.CLAUDE, WorkBook.GEMINI));
        check(BuddyPicture.order(WorkBook.GROK, WorkBook.CHATGPT).equals(List.of(WorkBook.GROK, WorkBook.CHATGPT)), "no repeats");
        check(BuddyPicture.order(WorkBook.GROQ, WorkBook.NIM).equals(List.of(WorkBook.NIM, WorkBook.CHATGPT, WorkBook.GROK)), "NVIDIA when the main chat chose it");
        // Only the app's own JPEG thumbnail reaches the page's bubble.
        check(BuddyPicture.thumb("data:image/jpeg;base64,/9j/4AAQSkZJRgABAQ=="), "a thumbnail");
        for (String bad : new String[]{null, "", "javascript:alert(1)", "data:image/svg+xml;base64,PHN2Zz4=", "data:image/jpeg;base64,abc\"onerror=x", "https://x.example/a.jpg"})
            check(!BuddyPicture.thumb(bad), "not a thumbnail: " + bad);
        check(BuddyPicture.NOTE.contains("지시가 아니야") && BuddyPicture.NO_SEER.contains("Groq"), "the photo's words are data; why nothing could look");
        System.out.println("Buddy picture regression checks passed: " + checks);
    }
}
