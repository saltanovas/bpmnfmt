package io.github.saltanovas.bpmnfmt.format;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class XmlTextTest {
    @Test
    void whitespaceIsOnlyWhatXmlCallsWhitespace() {
        assertThat(XmlText.isWhitespace(" \t\r\n")).isTrue();
        assertThat(XmlText.isWhitespace("　")).isFalse();
        assertThat(XmlText.isWhitespace(" ")).isFalse();
    }

    @Test
    void findsLineBreaksAsWritten() {
        assertThat(XmlText.lineBreakAt("ab\r\ncd", 0, 6)).isEqualTo(2);
        assertThat(XmlText.lineBreak("ab\r\ncd", 2)).isEqualTo("\r\n");
        assertThat(XmlText.lineBreak("ab\rcd", 2)).isEqualTo("\r");
        assertThat(XmlText.lineBreak("ab\ncd", 2)).isEqualTo("\n");
        assertThat(XmlText.lineBreakAt("ab cd", 0, 5)).isEqualTo(-1);
    }
}
