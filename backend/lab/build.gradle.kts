// The annotation lab's command line: runs the designs on dev seeds, runs the held-out seeds once
// behind a lock, and writes the reports, the README block and the dashboard's data.
plugins { application }

dependencies {
    implementation(project(":core"))
}

application { mainClass.set("workbench.labcli.MainKt") }
