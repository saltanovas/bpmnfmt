package io.github.saltanovas.bpmnfmt.model;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The decoded text of a document and how to encode it again.
 *
 * <p>
 * Only UTF-8 is supported, with or without a byte order mark. Camunda Modeler always writes UTF-8,
 * and supporting a single encoding keeps the byte-exact round trip simple to guarantee.
 */
record SourceText(String text, boolean hasByteOrderMark) {
    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final Pattern DECLARED_ENCODING = Pattern
        .compile("\\A<\\?xml[^>]*?\\sencoding\\s*=\\s*[\"']([^\"']+)[\"']");

    static SourceText decode(byte[] bytes) {
        if (bytes.length == 0) {
            throw new BpmnDocumentException("The document is empty");
        }
        if (looksLikeUtf16Or32(bytes)) {
            throw new BpmnDocumentException(
                "UTF-16 and UTF-32 documents are not supported; use UTF-8"
            );
        }
        boolean hasBom = startsWithUtf8Bom(bytes);
        int offset = hasBom ? UTF8_BOM.length : 0;
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset))
                .toString();
        } catch (CharacterCodingException e) {
            throw new BpmnDocumentException("The document is not valid UTF-8", -1, -1, e);
        }
        Matcher declared = DECLARED_ENCODING.matcher(text);
        if (declared.find() && !declared.group(1).toUpperCase(Locale.ROOT).equals("UTF-8")) {
            throw new BpmnDocumentException(
                "The document declares encoding \"" + declared.group(1)
                    + "\"; only UTF-8 is supported"
            );
        }
        return new SourceText(text, hasBom);
    }

    byte[] encode() {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        if (!hasByteOrderMark) {
            return body;
        }
        byte[] result = new byte[UTF8_BOM.length + body.length];
        System.arraycopy(UTF8_BOM, 0, result, 0, UTF8_BOM.length);
        System.arraycopy(body, 0, result, UTF8_BOM.length, body.length);
        return result;
    }

    private static boolean startsWithUtf8Bom(byte[] bytes) {
        return bytes.length >= 3
               && bytes[0] == UTF8_BOM[0]
               && bytes[1] == UTF8_BOM[1]
               && bytes[2] == UTF8_BOM[2];
    }

    /** UTF-16 and UTF-32 byte order marks, or a zero byte in the first two positions. */
    private static boolean looksLikeUtf16Or32(byte[] bytes) {
        if (bytes.length >= 2) {
            int first = bytes[0] & 0xFF;
            int second = bytes[1] & 0xFF;
            return (first == 0xFE && second == 0xFF)
                   || (first == 0xFF && second == 0xFE)
                   || first == 0
                   || second == 0;
        }
        return false;
    }
}
