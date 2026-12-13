// A project that formats its BPMN files with bpmnfmt through Spotless.
// Copy the parts marked "bpmnfmt" into your own build. See README.md.
import com.diffplug.spotless.LineEnding
import io.github.saltanovas.bpmnfmt.spotless.BpmnfmtStep

buildscript {
    repositories {
        mavenLocal() // bpmnfmt isn't published yet: `./mvnw install` it first.
        mavenCentral()
    }
    dependencies {
        // bpmnfmt: the one place that decides which bpmnfmt formats this project.
        classpath("io.github.saltanovas.bpmnfmt:bpmn-spotless:0.1.0-SNAPSHOT")
    }
}

plugins {
    id("com.diffplug.spotless") version "8.12.0"
}

spotless {
    // bpmnfmt: format BPMN files inside the build, with the settings of .bpmnfmt.yaml.
    format("bpmn") {
        target("src/**/*.bpmn")
        // Keep each file's own line endings; bpmnfmt keeps them too.
        lineEndings = LineEnding.PRESERVE
        addStep(BpmnfmtStep.create(file(".bpmnfmt.yaml")))
    }
}
