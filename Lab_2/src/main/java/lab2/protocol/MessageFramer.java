package lab2.protocol;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * MessageFramer cuts raw TCP byte stream chunks into discrete line-delimited messages.
 * It properly handles:
 *  1. Messages split across multiple network packets/receives.
 *  2. Multiple messages arriving in a single packet/receive.
 *  3. Maximum message length protection against buffer-overflow/denial-of-service.
 */
public class MessageFramer {
    public static final int MAX_MESSAGE_LENGTH = 4096;
    private final InputStream inputStream;
    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    private final byte[] readBuffer = new byte[1024];

    public MessageFramer(InputStream inputStream) {
        this.inputStream = inputStream;
    }

    /**
     * Reads until the next newline-delimited message is available.
     * @return The next complete message as a String, or null if EOF is reached.
     * @throws IOException If a socket read error occurs.
     * @throws MessageTooLongException If a message exceeds MAX_MESSAGE_LENGTH without a newline.
     */
    public synchronized String nextMessage() throws IOException, MessageTooLongException {
        while (true) {
            byte[] currentBytes = buffer.toByteArray();
            int newlineIndex = findNewline(currentBytes);

            if (newlineIndex != -1) {
                // Extract message up to newline
                String message = new String(currentBytes, 0, newlineIndex, StandardCharsets.UTF_8);
                // Strip optional carriage return \r
                if (message.endsWith("\r")) {
                    message = message.substring(0, message.length() - 1);
                }

                // Reset buffer with remaining bytes
                buffer.reset();
                int remainingLength = currentBytes.length - (newlineIndex + 1);
                if (remainingLength > 0) {
                    buffer.write(currentBytes, newlineIndex + 1, remainingLength);
                }
                return message;
            }

            if (buffer.size() > MAX_MESSAGE_LENGTH) {
                buffer.reset();
                throw new MessageTooLongException("Message exceeded maximum allowed length of " + MAX_MESSAGE_LENGTH + " bytes");
            }

            int bytesRead = inputStream.read(readBuffer);
            if (bytesRead == -1) {
                // EOF reached
                if (buffer.size() > 0) {
                    String lastMessage = buffer.toString(StandardCharsets.UTF_8);
                    buffer.reset();
                    if (lastMessage.endsWith("\r")) {
                        lastMessage = lastMessage.substring(0, lastMessage.length() - 1);
                    }
                    if (!lastMessage.isEmpty()) {
                        return lastMessage;
                    }
                }
                return null;
            }

            buffer.write(readBuffer, 0, bytesRead);
        }
    }

    private int findNewline(byte[] data) {
        for (int i = 0; i < data.length; i++) {
            if (data[i] == '\n') {
                return i;
            }
        }
        return -1;
    }

    public static class MessageTooLongException extends Exception {
        public MessageTooLongException(String message) {
            super(message);
        }
    }
}

