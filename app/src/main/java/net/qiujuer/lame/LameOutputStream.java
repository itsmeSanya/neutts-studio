package net.qiujuer.lame;

import java.io.Closeable;
import java.io.Flushable;
import java.io.IOException;
import java.io.OutputStream;

/** Streaming PCM-to-MP3 adapter using a safely sized LAME output buffer. */
public class LameOutputStream implements Closeable, Flushable {
    private final Lame lame;
    private final OutputStream outputStream;
    private final byte[] outBuf;

    public LameOutputStream(Lame lame, OutputStream outputStream, int shortBufferSize) {
        this.lame = lame;
        this.outputStream = outputStream;
        int sampleCount = lame.getInChannels() == 1 ? shortBufferSize : shortBufferSize / 2;

        // LAME's bundled helper underestimates the required buffer for MPEG-2
        // rates such as 24 kHz. The documented safe bound is 1.25 * samples + 7200.
        int safeSize = (int) Math.ceil(1.25d * sampleCount + 7200d);
        int reportedSize = lame.getMp3bufferSize(sampleCount);
        this.outBuf = new byte[Math.max(safeSize, reportedSize)];
    }

    public void write(short[] samples, int length) throws IOException {
        if (length < 0 || length > samples.length) {
            throw new IOException("Invalid PCM sample count: " + length);
        }
        int count = lame.getInChannels() == 1
                ? lame.encode(samples, samples, length, outBuf)
                : lame.encodeInterleaved(samples, length >> 1, outBuf);
        if (count > 0) {
            outputStream.write(outBuf, 0, count);
        } else if (count < 0) {
            throw new IOException("LAME encode failed with code " + count
                    + " (output buffer capacity " + outBuf.length + " bytes)");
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
