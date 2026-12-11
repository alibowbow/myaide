package dev.jun.gyeot;

import dev.jun.gyeot.core.GeminiProtocol;
import dev.jun.gyeot.core.InterpreterConfig;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/**
 * 준: "통역이 아예 작동안해" (2026-12-04, 0.4.723, a screen recording): Gemini 4 Live Translate heard "Where", then nothing while
 * the user went on speaking, and the call before it ended with "번역 음성이 너무 많이 겹쳤어요". A Live Translate channel can stream
 * audio while nobody speaks. That silence (1) kept its channel the speaking one, so the other channel's translation waited until the
 * overlap limit closed the call, and (2) kept the phone speaker busy, so the echo guard held the microphone shut. Silence after a
 * channel's voice is not played (TranslationSession.AudioOrder), too much waiting drops its oldest part instead of ending the call,
 * and the echo guard sends a quiet room (zeros), never an end of input. On the old code this file throws at the overlap check.
 */
public final class InterpreterRegression {
    private static int checks;
    private static void check(boolean yes, String message) { if (!yes) throw new AssertionError(message); checks++; }
    /** 100 ms of 24 kHz 16-bit audio at a given peak. */
    private static byte[] chunk(int peak) {
        byte[] pcm = new byte[4800];
        for (int i = 0; i < pcm.length; i += 2) { short v = (short) (i % 8 == 0 ? peak : i % 8 == 4 ? -peak : 0); pcm[i] = (byte) v; pcm[i + 1] = (byte) (v >> 8); }
        return pcm;
    }
    private static int played(List<TranslationSession.AudioOrder.Part> parts, int channel) {
        int n = 0; for (TranslationSession.AudioOrder.Part part : parts) if (part.channel == channel) n++; return n;
    }

    public static void main(String[] args) throws Exception {
        order();
        session();
        System.out.println("InterpreterRegression: " + checks + " checks passed");
    }

    private static void order() {
        byte[] voice = chunk(6000), hum = chunk(120), zero = new byte[4800];
        check(TranslationSession.AudioOrder.peak(voice) == 6000 && TranslationSession.AudioOrder.peak(zero) == 0, "peak");

        // Silence from a channel that has not spoken is not played.
        TranslationSession.AudioOrder order = new TranslationSession.AudioOrder();
        List<TranslationSession.AudioOrder.Part> out = new ArrayList<>();
        for (int t = 0; t < 3000; t += 100) out.addAll(order.push(0, zero, t));
        check(out.isEmpty(), "silence before any voice is not played: " + out.size());
        check(order.silentBytes == 30 * 4800L, "and is counted for the log");

        // A pause inside a sentence stays; silence beyond the hangover goes.
        order = new TranslationSession.AudioOrder(); out.clear();
        long t = 0;
        for (int i = 0; i < 10; i++, t += 100) out.addAll(order.push(0, voice, t));
        for (int i = 0; i < 3; i++, t += 100) out.addAll(order.push(0, hum, t));
        for (int i = 0; i < 10; i++, t += 100) out.addAll(order.push(0, voice, t));
        check(played(out, 0) == 23, "a 0.3 s pause inside the translation is played: " + played(out, 0));
        out.clear();
        for (int i = 0; i < 50; i++, t += 100) out.addAll(order.push(0, zero, t));
        check(played(out, 0) == 4, "of 5 s of trailing silence only the hangover (0.4 s) is played: " + played(out, 0));

        // The case of the recording: channel 0 streams on (its voice, then endless silence) while channel 1 translates. Channel 1
        // is heard right after channel 0's voice ends, not held behind its silence.
        order = new TranslationSession.AudioOrder(); out.clear(); t = 0;
        for (int i = 0; i < 20; i++, t += 100) out.addAll(order.push(0, voice, t));
        for (int i = 0; i < 100; i++, t += 100) {
            out.addAll(order.push(0, zero, t));
            if (i >= 5) out.addAll(order.push(1, voice, t + 50));
            out.addAll(order.poll(t + 99));
        }
        check(played(out, 1) >= 90, "channel 1's translation plays while channel 0 streams silence: " + played(out, 1) + " of 95");
        check(order.droppedBytes == 0, "nothing dropped");

        // Two channels both speaking for longer than the limit: the oldest waiting part goes, the call does not end (old code threw
        // "번역 음성이 너무 많이 겹쳤어요").
        order = new TranslationSession.AudioOrder(); out.clear(); t = 0;
        try {
            for (int i = 0; i < 300; i++, t += 100) { out.addAll(order.push(0, voice, t)); out.addAll(order.push(1, voice, t + 50)); }
        } catch (IllegalStateException e) { throw new AssertionError("overlap ended the call: " + e.getMessage()); }
        check(order.droppedBytes > 0 && order.droppedBytes <= 300 * 4800L - TranslationSession.AudioOrder.LIMIT, "only what is over the limit is dropped: " + order.droppedBytes);
        out.clear();
        for (int i = 0; i < 10; i++, t += 100) out.addAll(order.push(0, zero, t));
        out.addAll(order.poll(t + 1000));
        check(played(out, 1) == TranslationSession.AudioOrder.LIMIT / 4800, "the newest 15 s of channel 1 plays afterwards: " + played(out, 1));
        check(order.droppedBytes % 4800 == 0, "whole parts dropped");
    }

    /** The session with two fake channels: no failure, silence never reaches the speaker, zeros are sent as audio. */
    private static void session() throws Exception {
        List<GeminiSession.Listener> listeners = new ArrayList<>();
        List<JSONObject> sent = new ArrayList<>();
        List<String> heard = new ArrayList<>(), failures = new ArrayList<>();
        TranslationSession session = new TranslationSession(new InterpreterConfig("ko", "en", InterpreterConfig.AUTO), new TranslationSession.Listener() {
            @Override public void audio(String target, byte[] pcm) { heard.add(target + ":" + TranslationSession.AudioOrder.peak(pcm)); }
            @Override public void failed(String reason, boolean retryable) { failures.add(reason); }
        }, (target, callbacks) -> {
            listeners.add(callbacks);
            return new TranslationSession.Channel() {
                public void connect() {}
                public boolean send(JSONObject message) { sent.add(message); return true; }
                public void close() {}
                public void afterClosed(Runnable done) { done.run(); }
            };
        });
        session.connect();
        for (GeminiSession.Listener l : listeners) l.ready();
        check(session.ready && listeners.size() == 2, "both channels ready");

        byte[] voice = chunk(5000), zero = new byte[4800];
        for (int i = 0; i < 400; i++) listeners.get(0).audio(zero);
        check(heard.isEmpty(), "a channel streaming silence plays nothing: " + heard.size());
        for (int i = 0; i < 400; i++) { listeners.get(0).audio(voice); listeners.get(1).audio(voice); }
        check(failures.isEmpty(), "40 s of both channels at once does not end the call: " + failures);
        check(!heard.isEmpty(), "the translation is played");
        check(session.report().contains("무음") && session.report().contains("버림"), "the log says what was not played: " + session.report());

        // The echo guard's frame: zeros as audio, never audioStreamEnd.
        sent.clear();
        session.audio(new byte[640]);
        check(sent.size() == 2 && sent.get(0).getJSONObject("realtimeInput").has("audio"), "a quiet frame goes to both channels as audio");
        check(GeminiProtocol.translationInput(sent.get(0)), "and is translation input");
        session.close();
    }
}
