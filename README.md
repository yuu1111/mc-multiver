# mc-multiver

Minecraft のバージョン別に Gradle サブプロジェクトを構成し、共通ソースから Mod をビルドします。JDK 21 と 25 を用意し、Gradle の JVM を JDK 25 に設定して `./gradlew -p sample build` を実行してください。

版別の言語データを生成して両 JAR に収録するには `./gradlew -p sample datagen build` を実行します。

[仕様・導入・ノード切替](docs/spec.md) · [サンプル](sample/settings.gradle.kts) · [MIT](LICENSE)
