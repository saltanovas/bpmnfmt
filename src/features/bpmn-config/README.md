# bpmn-config

Finds, loads and checks `.bpmnfmt.yaml`, the configuration file for a repository or project.

Builds on `bpmn-format` and `bpmn-layout` (their options are what the file sets).

## The file

```yaml
version: 1
format:
  indentation: 4
layout:
  spacing:
    horizontal: 60
    vertical: 40
  activity:
    width: 120
    height: 80
  gateway:
    size: 50
  event:
    size: 36
  grid:
    size: 10
  subprocess:
    padding: 30
```

Every key except `version` is optional.

| Key | Meaning | Default |
|---|---|---|
| `version` | Format version of this file. Required; this release reads only `1`. | none |
| `format.indentation` | Spaces per nesting level in the XML, 0 to 8. | 2, as Camunda Modeler writes |
| `layout.spacing.horizontal` | Gap between shapes that follow each other, left to right, 0 to 1000. | 50 |
| `layout.spacing.vertical` | Gap between shapes above each other, such as branches, 0 to 1000. | 40 |
| `layout.activity.width`, `.height` | Size of tasks and other activities, 1 to 1000. | 100 × 80, as Camunda Modeler draws them |
| `layout.gateway.size` | Width and height of gateways, 1 to 1000. | 50 |
| `layout.event.size` | Width and height of events, 1 to 1000. | 36 |
| `layout.grid.size` | The grid the centres of shapes are snapped to, 1 to 100. 1 turns the grid off. | 10, as Camunda Modeler snaps |
| `layout.subprocess.padding` | Space between the edge of a subprocess and its content, 0 to 1000. A little more is added on the left and top where needed to keep the content on the grid. | 30 |

Only settings for features that exist are accepted. New keys come with the features they control.

## Which file applies

A file applies to the BPMN files in its folder and below. For a BPMN file, bpmnfmt looks in its folder, then each parent folder, and takes the first `.bpmnfmt.yaml` it finds. It stops at the root of the Git repository (the first folder with a `.git` entry), so a file elsewhere on the machine, such as in your home folder, never applies by accident. With no file found, the defaults apply.

A caller can also name a file explicitly; then no search happens. The command line does this with `--config`.

## Loading is strict

Anything bpmnfmt doesn't understand is an error, never ignored: an unknown key, a wrong type (`indentation: "4"`), a value out of range, a duplicate key, a missing or newer `version`. The error names the file and, where known, the line. A typo therefore can't quietly leave the defaults in place.

## Main types

| Type | Purpose |
|---|---|
| `ConfigurationLoader` | `findNearestConfigurationFileFor(document)` finds the file that applies to a BPMN file, if there is one. `loadFrom(file)` turns a file into a `Configuration`, or refuses it. `loadDefaults()` is for when there is no file. |
| `Configuration` | The settings: the formatter's and the layout's options. |
| `ConfigurationException` | A file that can't be used: the file, the line if known, and the reason. |
