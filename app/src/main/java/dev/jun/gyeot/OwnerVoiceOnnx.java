package dev.jun.gyeot;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import dev.jun.gyeot.core.OwnerVoice;
import java.nio.FloatBuffer;
import java.util.Map;

/**
 * The speaker model (core/OwnerVoice) run by ONNX Runtime on the phone: an utterance's filter banks [1, frames, 80] in, the
 * voice's 256 numbers out. One at a time (the mode's own thread); two threads inside, so the phone's other work goes on. No
 * Android here: the same class runs against the desktop ONNX Runtime to check it.
 */
final class OwnerVoiceOnnx implements OwnerVoice.Embedder, AutoCloseable {
    private final OrtEnvironment env;
    private final OrtSession.SessionOptions options;
    private final OrtSession session;

    OwnerVoiceOnnx(String path) throws Exception {
        env = OrtEnvironment.getEnvironment();
        options = new OrtSession.SessionOptions();
        try {
            options.setIntraOpNumThreads(2);
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            session = env.createSession(path, options);
        } catch (Exception failed) { options.close(); throw failed; }
    }

    @Override public synchronized float[] embed(float[][] features) throws Exception {
        if (features == null || features.length == 0) return null;
        FloatBuffer in = FloatBuffer.allocate(features.length * OwnerVoice.BINS);
        for (float[] row : features) in.put(row);
        in.rewind();
        try (OnnxTensor tensor = OnnxTensor.createTensor(env, in, new long[]{1, features.length, OwnerVoice.BINS});
             OrtSession.Result out = session.run(Map.of(OwnerVoice.INPUT, tensor))) {
            Object value = out.get(0).getValue();
            if (!(value instanceof float[][] rows) || rows.length == 0 || rows[0].length != OwnerVoice.DIM) throw new IllegalStateException("목소리 모델의 답 모양이 달라요");
            return rows[0];
        }
    }

    @Override public synchronized void close() {
        try { session.close(); } catch (Exception ignored) {}
        options.close();
    }
}
