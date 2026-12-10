package bpmnfmt.experiments;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SourceTreeExperiment {

  @Test
  void offsetsAddressExactElementText() {
    for (String name : Fixtures.ALL) {
      String source = Fixtures.read(name);
      SourceTree tree = SourceTree.parse(source);
      assertThat(tree.root().start()).isEqualTo(source.indexOf("<bpmn:definitions"));
      assertThat(tree.root().end()).isEqualTo(source.length() - (source.endsWith("\n") ? 1 : 0));
      walk(tree, tree.root());
    }
  }

  private void walk(SourceTree tree, SourceTree.Element element) {
    String text = element.text(tree.source());
    assertThat(text).startsWith("<").contains(element.localName()).endsWith(">");
    for (SourceTree.Element child : element.children()) {
      assertThat(child.chunkStart()).isGreaterThanOrEqualTo(element.start());
      String chunkPrefix = tree.source().substring(child.chunkStart(), child.start());
      assertThat(chunkPrefix.strip()).satisfiesAnyOf(
          prefix -> assertThat(prefix).isEmpty(),
          prefix -> assertThat(prefix).startsWith("<!--").endsWith("-->"));
      walk(tree, child);
    }
  }
}
