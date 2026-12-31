package com.amirhossein.jalaseyar.ai;

import java.io.IOException;

public interface Summarizer extends AutoCloseable {
    String complete(String prompt, String grammar) throws IOException;
    void cancel();
    @Override void close();
}
