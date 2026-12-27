# mc-multiver 仕様

1 つの Java ソースツリーを Minecraft バージョンとローダーの組（ノード）ごとにコンパイルする Gradle Settings プラグイン。ソースに条件付きコメントを入れず、切替でもソースを生成・書き換えない。ライセンスは MIT。

## 導入

Gradle 9.2.1 と JDK 21・25 を用意する。26 系のシンボル解析には JDK 25 を使うため、`JAVA_HOME` と IDE の Gradle JVM を JDK 25 に設定し、`./gradlew -q javaToolchains` などで検出を確認する。初回は Maven と Minecraft の配布物の取得にネットワークが必要。プラグイン本体は Java 21 でビルドする。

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
    modId = "hello_multiver"
    node("1.21.1", Loader.NEOFORGE)
    node("26.4.1", Loader.NEOFORGE)
    active = "26.4.1-neoforge"
}

renames {
    since("1.21.11") {
        method("net.minecraft.resources.ResourceKey#location", "identifier",
            "()Lnet/minecraft/resources/Identifier;")
    }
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

## ファイルオーバーレイ

次の順で `java/` と `resources/` をそれぞれ探索する。同じ相対パスのファイルは最初の 1 つだけを採用する。ディレクトリ全体の置換やファイル内容のマージはしない。

1. `src/nodes/<ID>/`（例：`src/nodes/26.4.1-neoforge/`）
2. `src/versions/<Minecraft版>/`（例：`src/versions/26.4.1/`）
3. `src/loaders/<小文字のローダー>/`（例：`src/loaders/neoforge/`）
4. `src/main/`

上位ファイルを削除すると下位のファイルに戻る。Java の置換ではパッケージと相対パスを揃える。異なるパスに同じ完全修飾名のクラスを置いても置換しない。active は IDE に公開するルートだけを変え、ビルド時の優先順位は変えない。IDE によっては下位の同名ソースも表示される。

サンプルは `example/Translations.java` を 26.4.1 で差し替え、`assets/hello_multiver/lang/ja_jp.json` は 26.4.1-neoforge で差し替える。データ生成イベント、登録方法、コンストラクターの引数が異なるため、言語 Provider の差分は名前だけの変換には含めない。

## リネーム置換

共有 Java ソースは宣言したノードのうち最も新しい Minecraft 版の API 名で書く。`active` は基準版を変えない。順序は **共有ソース → ファイルオーバーレイ → リネーム置換 → ノード別コンパイル**。対象版より新しく基準版以下の境界だけを、版番号の数値順で新しい方から適用する。境界に一致するノードではその境界の新名を維持する。

```kotlin
renames {
    since("1.21.11") {
        type("net.minecraft.resources.ResourceLocation", "net.minecraft.resources.Identifier")
        method("net.minecraft.resources.ResourceKey#location", "identifier",
            "()Lnet/minecraft/resources/Identifier;")
        field("net.minecraft.client.resources.sounds.AbstractSoundInstance#location",
            "identifier", "Lnet/minecraft/resources/Identifier;")
    }
}
```

`type(旧型, 新型)`、`method(新側の宣言型#旧名, 新名, 新側の JVM 記述子)`、`field(新側の宣言型#旧名, 新名, 新側の JVM 記述子)` を使う。型は完全修飾バイナリ名（内部クラスは `$`）。記述子は型消去後で、メソッドの戻り値も含める。例：`(I)Ljava/lang/String;`。オーバーロードを区別するため記述子を省略しない。境界、種別、新側の所有者・名前・記述子が同じ行は最後の指定が勝つ。異なるキーは追加となる。多段変換では次の境界を調べる前に所有者と記述子の参照型も旧名に戻す。

`renameSources` は最新ノードのコンパイルクラスパスと選択済みソースを JDK の `JavacTask` に渡す。アノテーション処理は実行しない。`Trees` が解決した型、フィールド、メソッドの参照に対し、AST の識別子位置だけを編集する。文字列、コメント、ローカル変数、別の所有者、異なる記述子は対象外。旧版でしか成立しないオーバーレイがあるため、解析時の未解決名は推測で置換せず、最終的な型検査は対象ノードのコンパイラで行う。構文エラーや複数の置換先がある静的 import では停止する。後者は所有者を明示して呼び出す。

変換結果は `.multiver/nodes/<ID>/build/generated/renames/java/` に相対パスを保って出力する。元ファイルは書き換えない。適用行のないノードは元の入力を直接コンパイルする。旧版だけをビルドする場合も最新のクラスパスを準備する。IDE には編集用の元ソースを公開するため、旧版を active にすると新名を IDE が解決できない場合がある。宣言や override の改名、パッケージ移動、引数・処理の変更、スタブ、互換 API、Mixin の文字列・AW/AT 変換、インライン分岐は対象外。

### 同梱表と候補の生成

[同梱 TSV](../plugin/src/main/resources/dev/mcmultiver/renames.tsv) は UTF-8、タブ区切りの `since / kind / owner-or-new-type / new-name / new-descriptor / old-name-or-type`。`type` では名前・記述子の列を `-` とする。将来のスタブや文字列ターゲットの処理からも Java ソースを解析せず対応関係を読める。表は型 2 件、メソッド 3 件、フィールド 1 件に限定する。1.21.11 は Identifier と ResourceKey・音声関連、26.1 は GuiGraphicsExtractor が対象。

[NeoForge 1.21.11](https://docs.neoforged.net/primer/docs/1.21.11/) と [26.1](https://docs.neoforged.net/primer/docs/26.1/) の移行ガイドから境界と旧名・新名を確認し、[候補一覧](../scripts/rename_hints.txt) に記入する。26.4.1 の [公式配布情報](https://piston-meta.mojang.com/v1/packages/2e78ccd27d8b41f8450ba452a9d47689ee544578/26.4.1.json) には 1.21.1 と同じ `client_mappings` がなく、ガイドの短い名前だけでは宣言型や引数変更を一意に決められない。`Screen.render` と `extractRenderState` は引数が異なるため含めない。

```sh
./gradlew -p sample build
python scripts/rename_candidates.py sample/.multiver/nodes/1.21.1-neoforge/build/moddev/artifacts/neoforge-21.1.269.jar sample/.multiver/nodes/26.4.1-neoforge/build/moddev/artifacts/minecraft-patched-26.4.1.7-beta.jar scripts/rename_hints.txt > candidates.tsv
```

JDK 25 の `javap` を PATH に置くか `--javap` で指定する。型の入れ替わりと、公開・保護メンバーの static 有無、型対応を適用した記述子を照合する。一意の対応がない候補があれば非ゼロで終了する。出力は候補であり、意味の一致と中間版の境界をレビューしてから同梱表に反映する。ビルド中の自動取得や自動採用は行わない。

## ノード別 datagen

`nodes` で Mod 登録と同じ `modId` を指定すると各ノードに `datagen` を登録する。未指定なら通常のビルドだけを構成する。NeoForge のデータ生成を ModDevGradle の `runData` で実行し、ノードの Java toolchain から起動 JVM を選ぶ。1.21.1 は `data`、26.4.1 は `clientData` を使う。26.4.1 の独立した `serverData` は対象外。

```sh
./gradlew -p sample :1.21.1-neoforge:datagen
./gradlew -p sample :26.4.1-neoforge:datagen
./gradlew -p sample datagen build
```

最後のコマンドは両ノードで生成し、それぞれの JAR に収録する。作業場所は `.multiver/nodes/<ID>/build/run/datagen/`、出力先は同じノードの `build/generated/datagen/`。`.cache/` は収録せず、手書きのリソースと生成物が同じパスならビルドを失敗させる。通常の `build` は生成処理を起動せず、すでに存在する生成物を使う。Provider を変更した場合は再生成する。`clean` で生成物も削除される。

検証では `--info` の daemon PID・起動コマンドと、サンプルの生成イベントで出力する `hello_multiver datagen` の PID・Java 版・Java ホームを照合する。両ノードの出力と JAR の `assets/hello_multiver/lang/en_us.json` に対象の Minecraft 版だけが含まれることを確認する。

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
