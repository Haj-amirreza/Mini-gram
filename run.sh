#!/bin/bash
set -eu
cd "$(dirname "$0")"
mkdir -p .build
fetch() {
  file=.build/${1##*/}.jar
  test -f "$file" || curl -fsSL "https://repo.maven.apache.org/maven2/$1.jar" -o "$file"
  echo "$2  $file" | sha256sum -c -
}
fetch org/eclipse/jdt/ecj/3.36.0/ecj-3.36.0 a9a969911a55ffd7ad04d3ca4caf4f363b7b80a27701289dba3cc713084080c0
fetch org/xerial/sqlite-jdbc/3.42.0.0/sqlite-jdbc-3.42.0.0 53174d76087bb73cc29db9c02766fb921fd7fc652f7952f3609e0018e3dd5ded
fetch com/google/code/gson/gson/2.10.1/gson-2.10.1 4241c14a7727c34feea6507ec801318a3d4a90f070e4525681079fb94ee4c593
java -jar .build/ecj-3.36.0.jar -17 -cp .build/gson-2.10.1.jar -d .build src/Solar.java src/Archive.java src/Months.java src/MonthlyImport.java test/DriveTransport.java test/Run.java
if [ "$#" = 0 ]; then set -- "$(mktemp -d)"; fi
java -ea -cp '.build/*:.build' org.telegram.ui.Run "$@"
