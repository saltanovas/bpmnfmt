package bpmnfmt.experiments;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * Minimal stdin to stdout entry point used by the Spotless nativeCmd consumer experiment.
 * Only the formatted BPMN goes to stdout; failures go to stderr with a non-zero exit code.
 */
public final class StdinFormat {

  private StdinFormat() {}

  public static void main(String[] args) throws IOException {
    String input = new String(System.in.readAllBytes(), StandardCharsets.UTF_8);
    try {
      String output = SourcePreservingReorder.format(input);
      PrintStream out = new PrintStream(System.out, false, StandardCharsets.UTF_8);
      out.print(output);
      out.flush();
    } catch (RuntimeException e) {
      System.err.println("bpmnfmt: " + e.getMessage());
      System.exit(1);
    }
  }
}
