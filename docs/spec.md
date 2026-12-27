# mc-multiver 仕様

1 つの Java ソースツリーを Minecraft バージョンとローダーの組（ノード）ごとにコンパイルする Gradle Settings プラグイン。ソースに条件付きコメントを入れず、切替でもソースを生成・書き換えない。ライセンスは MIT。

## 導入

Gradle 9.2.1 と JDK 21・25 を用意し、`./gradlew -q javaToolchains` などで検出を確認する。初回は Maven と Minecraft の配布物の取得にネットワークが必要。プラグイン本体は Java 21 でビルドする。

Mod プロジェクトには [サンプル](../sample/settings.gradle.kts) と同じ `settings.gradle.kts` を 1 つ置く。`includeBuild` は mc-multiver のルートへの相対パスに変更する。例えば兄弟プロジェクトからは `includeBuild("../mc-multiver")`。別の Gradle プロジェクトとして `sample` を開くときは Gradle 9.2.1 を選択する。

```kotlin
import dev.mcmultiver.Loader

pluginManagement {
    includeBuild("..")
    repositories {
        gradlePluginPortal()
        maven("https://maven.neoforged.net/releases")
    }
}

plugins { id("dev.mcmultiver") }

rootProject.name = "hello-multiver"
nodes {
    node("1.21.1", Loader.NEOFORGE)
    node("26.4.1", Loader.NEOFORGE)
    active = "26.4.1-neoforge"
}
```

## ノードと成果物

| Minecraft | Loader | NeoForge | Java | 名前の解決 |
|---|---|---|---|---|
| 1.21.1 | NEOFORGE | 21.1.269 | 21 | NeoForm の公式マッピングを使用 |
| 26.4.1 | NEOFORGE | 26.4.1.7-beta | 25 | 非難読化済みの名前を使用 |

対応表は固定し、ネットワークから最新版を自動選択しない。`net.neoforged.moddev` 2.0.152 にノードごとの NeoForge バージョンを渡す。依存座標とマッピング処理は ModDevGradle と NeoForm に任せる。Fabric は `Loader.FABRIC` で表現できるが、Loom アダプターがないため設定時に拒否する。空の宣言、同一ノードの重複、未対応の版、未宣言の選択もエラーにする。

ID は `<Minecraft版>-<小文字のローダー>`。設定評価後に `.multiver/nodes/<ID>` を作成し、`:<ID>` として Gradle に登録する。ビルドスクリプトを複製しない。通常の `src/main/java` と `src/main/resources` を共有する。`META-INF/neoforge.mods.toml` 内の `${minecraft}` だけを出力時に置換する。サンプルの Mod ID と Mod バージョンは共通。JAR は Mod プロジェクトの `build/libs/<rootProject.name>-<ID>.jar` に出力する。

## 切替と確認

以下は mc-multiver ルートからの例。Windows では `./gradlew` を `./gradlew.bat` に置き換える。

```sh
./gradlew build
./gradlew test
./gradlew -p sample build
./gradlew -p sample :1.21.1-neoforge:jar
./gradlew -p sample switchNode '-Pmultiver.active=1.21.1-neoforge'
./gradlew -p sample activeNode
./gradlew -p sample switchNode '-Pmultiver.active=26.4.1-neoforge'
```

選択の優先順位は `-Pmultiver.active`、`.multiver/active`、DSL の `active`、先頭ノード。`switchNode` のみ選択を保存する。保存したノードを宣言から外した場合は有効な ID を指定して切り替え直す。`.multiver/` はローカル専用で Git 管理しない。

Gradle を再同期し、IDE のモジュール設定で Java とリソースのルートが選択先にだけ属することを確認する。Gradle Tooling API では `IdeaProject.getModules()` から各 `IdeaModule.getContentRoots()` の `getSourceDirectories()` と `getResourceDirectories()` を調べる。非選択ノードもプロジェクト一覧には残る。非選択側のコンパイルとリソース処理はタスク入力として同じディレクトリを直接参照するため、選択にかかわらず両方をビルドできる。

対応するのは共有 Java とリソースをそのまま両版で使える場合。オーバーレイ、datagen 分離、置換表、スタブ、互換 API、Mixin・AW/AT の変換、インライン分岐は行わない。

## 単一ビルドの合格条件

サンプルの 2 ノードを、同じ Gradle daemon が管理する 1 回の `build` で生成できること。プラグインのコンパイル対象が Java 21 でも、設定スクリプトとプラグインは daemon の JVM 上で動く。各ノードの Java toolchain はコンパイラなどの実行環境を選ぶもので、daemon を切り替えるものではない。

1. 追跡ファイルだけを新しいディレクトリに展開する。JDK 21 と 25 を Gradle から検出できるようにし、`JAVA_HOME` は開始前に JDK 25 に設定して最後まで変えない。依存の生成から検証する場合は新しい `GRADLE_USER_HOME` を使う。
2. ルートから `./gradlew -p sample build --no-build-cache --no-configuration-cache --info` を 1 回実行する。`-p sample` は Mod プロジェクトを選択する。ルートの `./gradlew build` だけではプラグイン本体しか検証できない。`includeBuild("..")` は開発中のプラグインの解決用であり、2 ノードはどちらも `sample` のサブプロジェクトとする。
3. daemon の PID と JVM バージョン、両ノードの `createMinecraftArtifacts`、`compileJava`、`jar` の実行結果、`compileJava` の実際のコンパイラを記録する。外部ツールやコンパイラの子 JVM は daemon と区別する。
4. `sample/build/libs` の両 JAR に `example/Hello.class` があることを確認する。1.21.1 は Java 21（class major 65）、26.4.1 は Java 25（69）とし、Mod メタデータの Minecraft 要求版も照合する。

ノード別に Gradle を起動した結果の合算は不可。両立しない場合は失敗したタスク、JVM、エラーを記録し、構成変更の判断を待つ。この判定にゲーム起動や datagen は含まない。

## 公式情報

- [Minecraft バージョン一覧](https://piston-meta.mojang.com/mc/game/version_manifest_v2.json)、[1.21.1 の Java 要件](https://piston-meta.mojang.com/v1/packages/467f556e32880aa59b8eb2d209e83d96202cf94a/1.21.1.json)、[26.4.1 の Java 要件](https://piston-meta.mojang.com/v1/packages/2e78ccd27d8b41f8450ba452a9d47689ee544578/26.4.1.json)
- [NeoForge Maven](https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml)、[ModDevGradle](https://plugins.gradle.org/plugin/net.neoforged.moddev)、[Fabric Loader](https://meta.fabricmc.net/v2/versions/loader)
