# ADR 0001: Edit the original text instead of regenerating the XML

Status: accepted, 10 December 2026.

## The problem

bpmnfmt has to read a `.bpmn` file, change it (for example, put the tasks in reading order), and save it again.

The obvious way is to let a library do both. Operaton, the library we use to understand BPMN, loads the file into Java objects (a "model": a `Process` object, `Task` objects, and so on). It can also do the reverse: turn those objects back into XML. That second step is what "writing with the model API" means. You load, change the objects, and Operaton generates a completely new XML file.

In Iteration 0 we tried this, and it doesn't work for a formatter. Even when we changed nothing at all, the saved file looked different:

```xml
<!-- original -->
<bpmn:task id="Review" name="Review order">
  <bpmn:incoming>Flow_1</bpmn:incoming>

<!-- after Operaton saves it, unchanged -->
<bpmn:task completionQuantity="1" id="Review" isForCompensation="false" name="Review order" startQuantity="1">

  <bpmn:incoming>Flow_1</bpmn:incoming>
```

- It adds attributes nobody wrote (`completionQuantity="1"` and similar default values).
- It sorts attributes alphabetically.
- It inserts blank lines, and adds more every time the file is saved again: 116 lines became 232, then 348.

So every run would produce a huge Git diff, and the result would never settle. Camunda Modeler would then change the file back on its next save. That defeats the purpose of a formatter, which is to make diffs smaller.

### Can't Operaton be configured not to do this?

We checked Operaton 2.2.2's source. Its writer has no settings at all: `Bpmn.convertToString` always uses the same fixed setup. Each problem has a different cause:

- **Added attributes** come from reading, not writing. Operaton checks the file against the BPMN schema while loading it, and Java's XML parser fills in every default value from the schema as it goes. Operaton has no option to turn that off. You can avoid it only by loading the file yourself, outside Operaton's public API, and then the file is no longer checked for BPMN errors.
- **Blank lines** come from Operaton turning on "indent" in Java's XML writer, which adds new line breaks next to the ones already in the file. You can avoid it by serializing Operaton's in-memory XML yourself without that option.
- **Sorted attributes** can't be avoided. Java's built-in XML tree stores attributes in alphabetical order, so the original order is lost the moment the file is loaded.

We tried both workarounds together on a 116-line test file. The extra attributes and blank lines were gone, but 57 of the 116 lines still differed: attributes were sorted, `<task ... />` lost its space before `/>`, and the first two lines were merged into one. So configuration helps, but not enough.

## Options

1. **Let Operaton generate the XML**, with the workarounds above, and clean up what's left afterwards. That means working around the library on every detail, and the original attribute order is lost anyway.
2. **Edit the original text directly.** Use Operaton only to understand the file. Then make the change by cutting and pasting pieces of the original text, like a careful human would in an editor.

## Decision

Option 2.

- Operaton reads the file and tells us what is in it: which tasks exist, how they are connected, whether the file is valid BPMN. We never ask it to write anything.
- A second, small parser (Woodstox) tells us exactly where each element starts and ends in the text, for example "the `Review` task is characters 1,204 to 1,388".
- To reorder tasks, we cut each task's text out and paste it back in the new position. To fix the diagram, we replace only the coordinate numbers.
- Before returning the result, we read it again and check that nothing changed except what we meant to change. If anything else changed, we refuse to save.

## What this means

- Everything we don't deliberately touch stays exactly as it was: attribute order, comments, quoting, line endings. A Git diff shows only the moves.
- We need one more library (Woodstox) and read each file twice. That costs about 0.4 seconds on a very large file of 8,000 elements.
- Later changes, such as fixing indentation, also have to be done as text edits.
