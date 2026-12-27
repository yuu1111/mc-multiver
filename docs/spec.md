# mc-multiver 仕様

1 つの Java ソースツリーを Minecraft バージョンとローダーの組（ノード）ごとにコンパイルする Gradle Settings プラグイン。ソースに条件付きコメントを入れず、切替では編集用のソースを書き換えない。ライセンスは MIT。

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
    compat("example.Translations") {
        bind("1.21.1", Loader.NEOFORGE, "example.LegacyTranslations")
        bind("26.4.1", Loader.NEOFORGE, "example.ClientTranslations")
    }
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

上位ファイルを削除すると下位のファイルに戻る。Java の置換ではパッケージと相対パスを揃える。異なるパスに同じ完全修飾名のクラスを置いても置換しない。active は IDE に公開するルートとスタブの有無を変えるが、ビルド時の優先順位は変えない。IDE によっては下位の同名ソースも表示される。

サンプルでは `assets/hello_multiver/lang/ja_jp.json` を 26.4.1-neoforge で差し替える。26.4.1 固有の `ServerRecipes` は版別の追加ファイルとし、両版で同じ目的を持つ言語データ生成には次の互換 API を使う。

## 利用者が持つ互換 API

`nodes` 内で `compat("契約の完全修飾名")` を宣言し、各 `bind(Minecraft版, Loader, 実装の完全修飾名)` で実装を 1 つ指定する。API は複数宣言できる。契約、実装、呼び出しコードはすべて Mod プロジェクトが持つ。プラグインは Minecraft 固有の互換ライブラリを提供しない。

| 配置 | サンプル |
|---|---|
| `src/main/java/` | [共通の契約と入口](../sample/src/main/java/example/Translations.java)、[呼び出し元](../sample/src/main/java/example/Hello.java) |
| `src/compat/1.21.1-neoforge/java/` | [旧版の登録処理](../sample/src/compat/1.21.1-neoforge/java/example/LegacyTranslations.java) |
| `src/compat/26.4.1-neoforge/java/` | [新版の登録処理](../sample/src/compat/26.4.1-neoforge/java/example/ClientTranslations.java) |
| `.multiver/nodes/<ID>/build/generated/compat/java/` | `generateCompat` が出力する `example/TranslationsBinding.java` |

各ノードは自分の `src/compat/<ID>/java/` 全体だけを追加の実装ルートとして使う。別ノードの実装は入力にしない。通常のオーバーレイと同じ相対パスを使わず、生成クラス名も手書き用に使わない。`active` は実装を選ばない。契約の重複、同じ契約とノードの重複、構成対象ノードへの割り当て漏れは設定エラーにする。互換 API を宣言しないプロジェクトには生成タスクも実装ルートも追加しない。

[サンプル設定](../sample/settings.gradle.kts) では、Mod 本体は `Translations.install(bus)` を呼ぶ。共通の契約が `TranslationsBinding.create()` で実装を取得し、言語キー、メッセージ書式、生成時のコールバックを渡す。1.21.1 向けには次のコードを生成する。

```java
package example;

public final class TranslationsBinding {
    private TranslationsBinding() {}
    public static example.Translations create() { return new example.LegacyTranslations(); }
}
```

26.4.1 の `create()` は `new example.ClientTranslations()` を返す。実行時の版判定、リフレクション、サービス探索はない。ファクトリーはトップレベルの契約と同じパッケージに `<契約名>Binding` として生成する。`create()` は呼ぶたびにインスタンスを作るため、実装にはそこから引数なしで呼べるコンストラクターが必要。実装の存在、可視性、契約への代入可否は Java コンパイラが検査する。引数が必要な処理は利用者の API メソッドで受け取れる。

| 差分 | 1.21.1 | 26.4.1 |
|---|---|---|
| イベント | `GatherDataEvent` | `GatherDataEvent.Client` |
| Provider 登録 | `createProvider` | `addProvider` |
| `LanguageProvider` の引数 | 出力先、Mod ID、言語 | 出力先、言語 |

クライアント専用イベントへの登録と引数の削除は単純な改名ではない。実装側がリスナーを登録し、共通コードにイベントのサブタイプを公開しない。生成コードも通常のコンパイル入力に含め、旧版ではリネーム解析の前に生成する。選択中のノードでは `switchNode` と IDE 同期でも生成する。同期タスクを実行しないクライアントでは `./gradlew -p sample generateCompat` を先に実行する。

### 置換表と互換 API の使い分け

- **メソッド宣言と override**：1.21.1 の `Screen.render(GuiGraphics, int, int, float)` と 26.4.1 の `Screen.extractRenderState(GuiGraphicsExtractor)` は引数も処理の段階も異なる。名前の置換ではマウス座標や部分 tick の扱いを決められない。実クラスの継承と `@Override` は各実装側に置き、共通の描画処理には必要な情報を契約で渡す。参照だけを変える置換表で宣言を一律に改名しない。
- **パッケージ移動**：実 JAR の `net.minecraft.data.models.ModelProvider` は新版では `net.minecraft.client.data.models.ModelProvider` にあり、両方に `ModelProvider(PackOutput)` がある。単純名が同じなので識別子の末尾だけを変えても import は直らない。現行表は同一パッケージ内の改名に使い、移動した型の import と生成は実装側に置く。純粋な移動を将来表で扱うには、完全修飾参照と import の更新、同名型の衝突処理が必要になる。
- **合併スタブの曖昧さ**：例えば `ResourceKey.createRegistryKey(null)` の新旧オーバーロードを共通 API にそのまま並べない。共通側では文字列など意味の定まる値を 1 種類だけ受け、実装で `ResourceLocation` または `Identifier` に変換してから型の明確な引数を渡す。スタブは実行時の変換や引数の補完を行わない。

## リネーム置換

共有 Java ソースは宣言したノードのうち最も新しい Minecraft 版の API 名で書く。`active` は基準版を変えない。順序は **共有ソース → ファイルオーバーレイ → ノード別実装と生成ファクトリーの追加 → リネーム置換 → ノード別コンパイル**。対象版より新しく基準版以下の境界だけを、版番号の数値順で新しい方から適用する。境界に一致するノードではその境界の新名を維持する。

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

変換結果は `.multiver/nodes/<ID>/build/generated/renames/java/` に相対パスを保って出力する。元ファイルは書き換えない。適用行のないノードは元の入力を直接コンパイルする。旧版だけをビルドする場合も最新のクラスパスを準備する。IDE には編集用の元ソースを公開する。メソッド宣言・override、パッケージ移動、引数や処理の変更は上記の互換 API 側で扱い、リネーム置換では変換しない。Mixin の文字列・AW/AT 変換とインライン分岐は対象外。

### 同梱表と候補の生成

[同梱 TSV](../plugin/src/main/resources/dev/mcmultiver/renames.tsv) は UTF-8、タブ区切りの `since / kind / owner-or-new-type / new-name / new-descriptor / old-name-or-type`。`type` では名前・記述子の列を `-` とする。IDE 用スタブの生成や将来の文字列ターゲットの処理からも Java ソースを解析せず対応関係を読める。表は型 2 件、メソッド 3 件、フィールド 1 件に限定する。1.21.11 は Identifier と ResourceKey・音声関連、26.1 は GuiGraphicsExtractor が対象。

[NeoForge 1.21.11](https://docs.neoforged.net/primer/docs/1.21.11/) と [26.1](https://docs.neoforged.net/primer/docs/26.1/) の移行ガイドから境界と旧名・新名を確認し、[候補一覧](../scripts/rename_hints.txt) に記入する。26.4.1 の [公式配布情報](https://piston-meta.mojang.com/v1/packages/2e78ccd27d8b41f8450ba452a9d47689ee544578/26.4.1.json) には 1.21.1 と同じ `client_mappings` がなく、ガイドの短い名前だけでは宣言型や引数変更を一意に決められない。`Screen.render` と `extractRenderState` は引数が異なるため含めない。

```sh
./gradlew -p sample build
python scripts/rename_candidates.py sample/.multiver/nodes/1.21.1-neoforge/build/moddev/artifacts/neoforge-21.1.269.jar sample/.multiver/nodes/26.4.1-neoforge/build/moddev/artifacts/minecraft-patched-26.4.1.7-beta.jar scripts/rename_hints.txt > candidates.tsv
```

JDK 25 の `javap` を PATH に置くか `--javap` で指定する。型の入れ替わりと、公開・保護メンバーの static 有無、型対応を適用した記述子を照合する。一意の対応がない候補があれば非ゼロで終了する。出力は候補であり、意味の一致と中間版の境界をレビューしてから同梱表に反映する。ビルド中の自動取得や自動採用は行わない。

## 旧版を編集するときの IDE 用スタブ

置換が必要なノードを選択すると、編集用の Java ルートを `multiverIde` ソースセットに割り当てる。`switchNode` は選択の保存前に `generateIdeStubs` を実行する。ModDevGradle の IDE 同期タスクにも登録する。同期タスクを実行しないクライアントや `clean` 後は、次のように明示的に生成してから Gradle を再読込する。

```sh
./gradlew -p sample switchNode '-Pmultiver.active=1.21.1-neoforge'
./gradlew -p sample :1.21.1-neoforge:generateIdeStubs
./gradlew -p sample :1.21.1-neoforge:compileMultiverIdeJava
```

最後のコマンドは置換前のソースを IDE 用クラスパスで検査する任意のタスク。実際の `build` はこの検査に依存しない。`.multiver/nodes/<ID>/build/ide/multiver-stubs/` のクラス群は `multiverIde` のコンパイル専用で、Gradle の IDEA モデルでは `PROVIDED` として旧版 JAR より先に置く。`main` のコンパイル、リネーム解析、実行、datagen、Mod JAR にスタブや IDE 検査の出力は含めない。

### 生成と合併

同梱 TSV に利用者の指定を反映し、対象版と基準版の間の行だけを使う。ASM で両ノードのクラスパスから実クラスを読み、最新側に存在して旧側にない型、または名前と JVM 記述子が一致するメンバーが旧側にない宣言型を選ぶ。最新側の継承、インターフェース、アクセス修飾子、ジェネリック署名、例外宣言などを保つ。旧側にない親型や内部クラスも補う。元のメソッド本体は読み込まず、具象メソッドは実行すると例外になる Java 21 形式のヘッダーを作る。

同じ完全修飾名のクラスを 2 つ並べてもメンバーは合併されない。そこで最新の宣言に、旧版固有の非 private・非 synthetic のメソッドとフィールドを加える。型消去後の名前と引数が同じメソッド、同名フィールドは最新側を優先する。戻り値だけの違いを別のオーバーロードとして表現できないためである。新旧両方の型を引数に取る候補があると IDE の解決結果が実物と異なることがある。例えば `ResourceKey.createRegistryKey(null)` は各版単独ではコンパイルできるが、合併時は `Identifier` と `ResourceLocation` のどちらも選べず曖昧になる。型のある式を使えばこの競合は起きない。実際の対象版での可否は通常の `compileJava` で確認する。

スタブはリネーム対象の API を編集するためのもので、最新の全 API を再現しない。旧版にない任意の引数型や戻り値型まで再帰的に生成するわけではない。最新側で実宣言が見つからない場合は推測で追加しない。

### IDE モデルの確認

旧版選択後、Gradle Tooling API の `IdeaProject` で旧版モジュールのソースルートと `IdeaSingleEntryLibraryDependency` を取得する。`COMPILE` と `PROVIDED` を列挙順のまま使い、サンプルの共通ソース、選択した実装、生成したファクトリーと、`GuiGraphicsExtractor.guiWidth()`、`ResourceKey<?>` の `identifier()` と `location()` を呼ぶ検査用コードを `javac --release 21 -proc:none` でコンパイルする。最新ノードの実 JAR を検査に足したり、検査側で依存順を変えたりしない。

## ノード別 datagen

`nodes` で Mod 登録と同じ `modId` を指定すると各ノードに `datagen` を登録する。未指定なら通常のビルドだけを構成する。ModDevGradle の各起動にはノードの Java toolchain を使う。1.21.1 は `runData`（`data`、Java 21）、26.4.1 は `runData`（`clientData`）と `runServerData`（`serverData`）を別々の Java 25 プロセスで実行する。26.4.1 の `datagen` は両方を起動する。

```sh
./gradlew -p sample :1.21.1-neoforge:datagen
./gradlew -p sample :26.4.1-neoforge:runServerData
./gradlew -p sample :26.4.1-neoforge:datagen
./gradlew -p sample datagen build
```

最後のコマンドは両ノードで生成し、それぞれの JAR に収録する。`.multiver/nodes/<ID>/build/` の下で `runData` は `run/datagen/` と `generated/datagen/`、`runServerData` は `run/serverData/` と `generated/serverData/` を作業場所と出力先に使う。生成キャッシュを共有しない。`.cache/` は収録せず、手書きのリソースと生成物が同じパスならビルドを失敗させる。通常の `build` は生成処理を起動せず、すでに存在する生成物を使う。Provider を変更した場合は再生成する。`clean` で生成物も削除される。

検証では `--info` の daemon PID・起動コマンドと、サンプルの生成イベントで出力する `hello_multiver datagen` の PID・Java 版・Java ホームを照合する。両ノードの出力と JAR の `assets/hello_multiver/lang/en_us.json` に対象の Minecraft 版だけが含まれることを確認する。サンプルの `GatherDataEvent.Server` が出力する `data/hello_multiver/recipe/sticks_from_bamboo.json` は 26.4.1 の JAR だけに収録され、出力ファイルと一致することを確認する。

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
