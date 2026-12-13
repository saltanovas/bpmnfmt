package io.github.saltanovas.bpmnfmt.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Input that cannot be processed safely is refused with a reason and, where known, a line. */
class BpmnDocumentRefusalTest {
    private static final String LINEAR = Fixtures.text("linear/linear");

    @Test
    void refusesEmptyInput() {
        assertRefused(new byte[0], "empty");
    }

    @Test
    void refusesUtf16WithAndWithoutByteOrderMark() {
        byte[] withBom = ("﻿" + LINEAR).getBytes(StandardCharsets.UTF_16BE);
        byte[] withoutBom = LINEAR.getBytes(StandardCharsets.UTF_16LE);

        assertRefused(withBom, "UTF-16");
        assertRefused(withoutBom, "UTF-16");
    }

    @Test
    void refusesBytesThatAreNotUtf8() {
        byte[] latin1 = LINEAR.replace("Check order", "Prüfen")
            .getBytes(StandardCharsets.ISO_8859_1);

        assertRefused(latin1, "not valid UTF-8");
    }

    @Test
    void refusesOtherDeclaredEncodings() {
        String declared = LINEAR.replaceFirst("encoding=\"UTF-8\"", "encoding=\"ISO-8859-1\"");

        assertThat(declared).isNotEqualTo(LINEAR);
        assertRefused(utf8(declared), "ISO-8859-1");
    }

    @Test
    void refusesDocumentTypeDeclarationsWithoutReadingEntities(@TempDir Path temp)
        throws Exception {
        Path secret = Files.writeString(temp.resolve("secret.txt"), "TOP-SECRET");
        String xxe = withDoctype(
            "<!DOCTYPE bpmn:definitions [<!ENTITY xxe SYSTEM \"" + secret.toUri() + "\">]>",
            "&xxe;"
        );

        BpmnDocumentException refusal = assertRefused(utf8(xxe), "DOCTYPE");
        assertThat(refusal).hasMessageNotContaining("TOP-SECRET");
        assertThat(refusal.line()).hasValue(2);
    }

    @Test
    void refusesEntityExpansion() {
        String bomb = withDoctype(
            "<!DOCTYPE bpmn:definitions [<!ENTITY a \"aaaaaaaaaa\">"
                + "<!ENTITY b \"&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;\">]>",
            "&b;"
        );

        assertRefused(utf8(bomb), "DOCTYPE");
    }

    @Test
    void refusesMalformedXmlWithItsPosition() {
        String malformed = LINEAR.replace("</bpmn:userTask>", "</bpmn:task>");

        BpmnDocumentException refusal = assertRefused(utf8(malformed), "not well-formed");
        assertThat(refusal.line()).isPresent();
        assertThat(refusal.column()).isPresent();
        assertThat(refusal.reason()).startsWith("The document is not well-formed XML");
        assertThat(refusal.getMessage()).isEqualTo(
            "line " + refusal.line().orElseThrow() + ", column " + refusal.column().orElseThrow()
                + ": " + refusal.reason()
        );
    }

    @Test
    void refusesDuplicateIds() {
        String duplicate = LINEAR.replace("id=\"Task_B\"", "id=\"Task_A\"");

        assertThat(duplicate).isNotEqualTo(LINEAR);
        assertRefused(utf8(duplicate), "Task_A");
    }

    @Test
    void refusesSchemaViolationsWithTheirLine() {
        byte[] invalid = Fixtures.bytes("invalid/root-element-after-diagram");

        BpmnDocumentException refusal = assertRefused(invalid, "not valid BPMN");
        assertThat(refusal.line()).hasValue(98);
        assertThat(refusal).hasMessageStartingWith("line 98: ").hasMessageContaining("message");
    }

    @Test
    void refusesBrokenReferences() {
        String broken = LINEAR.replaceFirst("sourceRef=\"Start\"", "sourceRef=\"Missing\"");

        assertThat(broken).isNotEqualTo(LINEAR);
        assertRefused(utf8(broken), "Missing");
    }

    private static String withDoctype(String doctype, String name) {
        return LINEAR.replace("<bpmn:definitions ", doctype + "\n<bpmn:definitions ")
            .replace("name=\"Check order\"", "name=\"" + name + "\"");
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static BpmnDocumentException assertRefused(byte[] input, String reason) {
        BpmnDocumentException refusal = catchThrowableOfType(
            BpmnDocumentException.class,
            () -> BpmnDocument.read(input)
        );
        assertThat(refusal).as("refusal").isNotNull().hasMessageContaining(reason);
        assertThatThrownBy(() -> BpmnDocument.read(input))
            .isInstanceOf(BpmnDocumentException.class);
        return refusal;
    }
}
