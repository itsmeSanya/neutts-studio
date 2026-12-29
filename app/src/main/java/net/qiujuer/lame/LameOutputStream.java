package net.qiujuer.lame;

import java.io.Closeable;
import java.io.Flushable;
import java.io.IOException;
import java.io.OutputStream;

/** Streaming PCM-to-MP3 adapter using the ARM64-safe LAME wrapper. */
public class LameOutputStream implements Closeable, Flushable {
    private final Lame lame;
    private final OutputStream outputStream;
    private final byte[] outBuf;

    public LameOutputStream(Lame lame, OutputStream outputStream, int shortBufferSize) {
        this.lame = lame;
        this.outputStream = outputStream;
        int sampleCount = lame.getInChannels() == 1 ? shortBufferSize : shortBufferSize / 2;
        this.outBuf = new byte[lame.getMp3bufferSize(sampleCount)];
    }

    public void write(short[] samples, int length) throws IOException {
        int count = lame.getInChannels() == 1
                ? lame.encode(samples, samples, length, outBuf)
                : lame.encodeInterleaved(samples, length >> 1, outBuf);
        if (count > 0) {
            outputStream.write(outBuf, 0, count);
        } else if (count < 0) {
            throw new IOException("LAME encode failed with code " + count);
        }
    }

    @Override
    public void flush() throws IOException {
        int count;
        do {
            count = lame.flush(outBuf);
            if (count > 0) outputStream.write(outBuf, 0, count);
            else if (count < 0) throw new IOException("LAME flush failed with code " + count);
        } while (count > 0);
        outputStream.flush();
    }

    @Override
    public void close() throws IOException {
        IOException failure = null;
        try {
            flush();
        } catch (IOException e) {
            failure = e;
        }
        try {
            lame.close();
        } finally {
            try {
                outputStream.close();
            } catch (IOException e) {
                if (failure == null) failure = e;
            }
        }
        if (failure != null) throw failure;
    }
}
