# bpmn-config

Finds, reads and checks `.bpmnfmt.yaml`, the configuration file for a repository or project.

Builds on `bpmn-format` (its options are what the file sets).

## The file

```yaml
version: 1
format:
  indentation: 4
```

| Key | Meaning | Default |
|---|---|---|
| `version` | Format version of this file. Required; this release reads only `1`. | none |
| `format.indentation` | Spaces per nesting level in the XML, 0 to 8. | 2, as Camunda Modeler writes |

Only settings for features that exist are accepted. New keys come with the features they control.

## Which file applies

A file applies to the BPMN files in its folder and below. For a BPMN file, bpmnfmt looks in its folder, then each parent folder, and takes the first `.bpmnfmt.yaml` it finds. It stops at the root of the Git repository (the first folder with a `.git` entry), so a file elsewhere on the machine, such as in your home folder, never applies by accident. With no file found, the defaults apply.

A caller can also name a file explicitly; then no search happens. The command line does this with `--config`.

## Reading is strict

Anything bpmnfmt doesn't understand is an error, never ignored: an unknown key, a wrong type (`indentation: "4"`), a value out of range, a duplicate key, a missing or newer `version`. The error names the file and, where known, the line. A typo therefore can't quietly leave the defaults in place.

## Main types

| Type | Purpose |
|---|---|
| `ConfigurationFile` | `forDocument(path)`, `find(path)` and `read(file)`. |
| `Configuration` | The settings, with `defaults()`. For now only the formatter's options. |
| `ConfigurationException` | A file that can't be used: the file, the line if known, and the reason. |
