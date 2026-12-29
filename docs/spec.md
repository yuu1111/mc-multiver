# mc-multiver 仕様

1 つの Java ソースツリーを Minecraft バージョンとローダーの組（ノード）ごとにコンパイルする Gradle Settings プラグイン。ソースに条件付きコメントを入れず、切替では編集用のソースを書き換えない。ライセンスは MIT。

## 対応範囲と差分の置き場所（C方式）

対象は Minecraft **1.20.1・1.21.1・26.4.1**。それぞれ NeoForge と Fabric の 2 ローダーに対応する。サブプロジェクトはこの [6 ノード](#ノードと成果物) から宣言した分だけ生成する。任意の版を指定して変換したり、任意の Java 分岐をビルド時に評価したりするツールではない。

共通コードは新しい版の名前で書く。差分を見つけたら、まず名前だけの違いか、呼び出し方の違いか、ファイル全体の違いかを判断する。

| 判断基準 | 選ぶ仕組み | サンプルでの用途 |
|---|---|---|
| 契約と意味が同じで、同一パッケージの型名やメンバー名だけが違う | [リネーム表](#リネーム置換) | `Identifier` を旧版の `ResourceLocation` に置換する |
| 呼び出し側を共通にできるが、引数・戻り値・処理手順や登録先が違う | [利用者が持つ互換 API](#利用者が持つ互換-api) | `GreetingScreen` の契約を保ち、描画処理を実装側に分ける |
| 型の有無、継承関係、エントリーポイント、リソースなど、ファイル単位で切り替えたい | [ファイルオーバーレイ](#ファイルオーバーレイ) | ローダー別の起動クラスやノード固有の翻訳ファイルを選ぶ |

小さな値の差も同じ基準で扱う。例えば複数の呼び出し元で使う定数は、同じパスのクラスを版別に置く。処理の違いが増えたら契約を定め、実装を版別・ローダー別に選ぶ。共通コードに旧版では存在しない型を持ち込まない。

インライン分岐（B方式）は採用しない。ビルドで片側を消せても、編集時には両側の型と import を解決する必要があり、スタブだけで補える範囲を超えるためである。専用のエディタ拡張や実行時の互換ライブラリは必要ない。

## 導入

Gradle 9.9.4 と JDK 17・21・25 を用意する。26 系のシンボル解析には JDK 25 を使うため、`JAVA_HOME` と IDE の Gradle JVM を JDK 25 に設定し、`./gradlew -q javaToolchains` などで検出を確認する。初回は Maven と Minecraft の配布物の取得にネットワークが必要。プラグイン本体は Java 25 でビルドする。

Mod プロジェクトには次の例をもとに `settings.gradle.kts` を 1 つ置く。`includeBuild` は mc-multiver のルートへの相対パスに変更する。例えば兄弟プロジェクトからは `includeBuild("../mc-multiver")`。別の Gradle プロジェクトとして `packages/sample` を開くときは Gradle 9.9.4 を選択する。

```kotlin
import io.github.yuu1111.mcmultiver.Loader

pluginManagement {
    includeBuild("../..") { name = "mc-multiver" }
    repositories {
        maven("https://maven.fabricmc.net/") { content { includeGroupByRegex("net[.]fabricmc.*") } }
        gradlePluginPortal()
        maven("https://maven.neoforged.net/releases")
    }
}

plugins { id("io.github.yuu1111.mcmultiver") }

rootProject.name = "hello-multiver"
nodes {
    modId = "hello_multiver"
    node("1.21.1", Loader.NEOFORGE)
    node("1.20.1", Loader.NEOFORGE)
    node("26.4.1", Loader.NEOFORGE)
    node("1.21.1", Loader.FABRIC)
    node("1.20.1", Loader.FABRIC)
    node("26.4.1", Loader.FABRIC)
    active = "26.4.1-neoforge"
    compat("example.platform.LoaderInfo") {
        bind("1.21.1", Loader.NEOFORGE, "example.platform.NeoForgeInfo")
        bind("1.20.1", Loader.NEOFORGE, "example.platform.NeoForgeInfo")
        bind("26.4.1", Loader.NEOFORGE, "example.platform.NeoForgeInfo")
        bind("1.21.1", Loader.FABRIC, "example.platform.FabricInfo")
        bind("1.20.1", Loader.FABRIC, "example.platform.FabricInfo")
        bind("26.4.1", Loader.FABRIC, "example.platform.FabricInfo")
    }
    compat("example.client.screen.GreetingScreen") {
        bind("1.21.1", Loader.FABRIC, "example.client.screen.LegacyGreetingScreen")
        bind("1.20.1", Loader.FABRIC, "example.client.screen.LegacyGreetingScreen")
        bind("26.4.1", Loader.FABRIC, "example.client.screen.ClientGreetingScreen")
        bind("1.21.1", Loader.NEOFORGE, "example.client.screen.LegacyGreetingScreen")
        bind("1.20.1", Loader.NEOFORGE, "example.client.screen.LegacyGreetingScreen")
        bind("26.4.1", Loader.NEOFORGE, "example.client.screen.ClientGreetingScreen")
    }
    compat("example.datagen.lang.Translations") {
        bind("1.21.1", Loader.FABRIC, "example.datagen.lang.FabricTranslations")
        bind("1.20.1", Loader.FABRIC, "example.datagen.lang.FabricTranslations")
        bind("26.4.1", Loader.FABRIC, "example.datagen.lang.FabricTranslations")
        bind("1.21.1", Loader.NEOFORGE, "example.datagen.lang.LegacyTranslations")
        bind("1.20.1", Loader.NEOFORGE, "example.datagen.lang.LegacyTranslations")
        bind("26.4.1", Loader.NEOFORGE, "example.datagen.lang.ClientTranslations")
    }
}

renames {
    since("1.21.11") {
        method("net.minecraft.resources.ResourceKey#location", "identifier",
            "()Lnet/minecraft/resources/Identifier;")
    }
}
```

ルートの Gradle ビルドには `:packages:plugin`（本体）と `:packages:e2e`（任意の連携）を登録する。`packages/sample` は独立した Mod ビルドで、`includeBuild("../..")` から両プラグインを解決する。

[サンプルの設定](../packages/sample/settings.gradle.kts) は、テスト用の JUnit を両プラグインと同じ[バージョンカタログ](../gradle/libs.versions.toml)から取得する。自分の Mod で別のカタログを使う場合、サンプルの `versionCatalogs` ブロックは不要。サンプルのテスト用依存もコピーする場合は `libs.junit.jupiter` と `libs.junit.launcher` を自分の設定に合わせる。

## ノードと成果物

| Minecraft | Loader | NeoForge または Fabric API | Java | 名前の解決 |
|---|---|---|---|---|
| 1.20.1 | NEOFORGE | 1.20.1-47.1.106 | 17 | MCP の公式名から SRG に再難読化 |
| 1.20.1 | FABRIC | 0.92.13+1.20.1 | 17 | 配布時に intermediary に変換 |
| 1.21.1 | NEOFORGE | 21.1.269 | 21 | NeoForm の公式マッピングを使用 |
| 26.4.1 | NEOFORGE | 26.4.1.7-beta | 25 | 非難読化済みの名前を使用 |
| 1.21.1 | FABRIC | 0.116.19+1.21.1 | 21 | Mojang 公式名でコンパイルし、配布時に intermediary に変換 |
| 26.4.1 | FABRIC | 0.170.1+26.4.1 | 25 | 非難読化済みの official 名を使用 |

1.20.1 は [公式では Forge 推奨](https://docs.neoforged.net/user/docs/)だが、ここでは [NeoForged の forge](https://maven.neoforged.net/releases/net/neoforged/forge/maven-metadata.xml) を使う。`net.neoforged.moddev.legacyforge` の `enable` に `neoForgeVersion` を渡し、`META-INF/mods.toml` と `reobfJar` を採用する。MinecraftForge への代替ではない。Fabric API は [公式 Maven](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/maven-metadata.xml) で同じ Minecraft 版の配布物を選ぶ。

[1.20.1 の改名候補](../scripts/rename_1201_hints.txt) は 1.21.1 の JAR と照合する。描画の Chunk → Section は改名表、`ResourceLocation` のコンストラクターと `parse`、言語生成の引数、旧イベントバスの違いはノード別実装で扱う。サンプルの 1.20.1 では、[配布 JAR の検査とクライアントでの動作確認](#1201-の配布クライアント)を分けて行う。

対応表は固定し、ネットワークから最新版を自動選択しない。`net.neoforged.moddev` 2.0.152 にノードごとの NeoForge バージョンを渡す。依存座標とマッピング処理は ModDevGradle と NeoForm に任せる。Fabric は Loom 1.20.2 と Fabric Loader 0.20.1 を使う。1.20.1 と 1.21.1 では `net.fabricmc.fabric-loom-remap` と `modImplementation`、26.4.1 では `net.fabricmc.fabric-loom` と `implementation` を使う。空の宣言、同一ノードの重複、未対応の版、未宣言の選択もエラーにする。

ID は `<Minecraft版>-<小文字のローダー>`。設定評価後に `.multiver/nodes/<ID>` を作成し、`:<ID>` として Gradle に登録する。ビルドスクリプトを複製しない。通常の `src/main/java` と `src/main/resources` を共有する。`META-INF/neoforge.mods.toml` 内の `${minecraft}` だけを出力時に置換する。サンプルの Mod ID と Mod バージョンは共通。JAR は Mod プロジェクトの `build/libs/<rootProject.name>-<ID>.jar` に出力する。

Fabric では `nodes.modId` を指定し、[fabric.mod.json のテンプレート](../packages/sample/src/loader/fabric/resources/fabric.mod.json) をローダー別リソースに置く。`processResources` が `${modId}`、`${minecraft}`、`${loader}`、`${api}`、`${java}`、`${version}`（ルートプロジェクトの版）を展開する。エントリーポイント、Mixin、AW は使用するものだけをテンプレートに記す。旧版の配布物は `remapJar` の出力で、`jar` の出力は開発用。新版は `jar` の出力をそのまま配布する。

## 既存プロジェクトに配置する場合

ノード宣言は `node` のみ。`node(版, ローダー)` は専用の Java プロジェクトを生成する。既存の起動タスクや配布単位を保つ場合は、`node(版, ローダー, List<String>)` に `include` 済みの Java プロジェクトの絶対パスを順に渡す。依存版は自動生成と同じプロファイルから決まる。Groovy では `[":client", ":server"]`、Kotlin では `listOf(":client", ":server")` を使う。空リストは不可。既定を上書きする場合は従来どおり `node(版, ローダー, 依存版, パス...)` と書く。同じビルド内で両配置を併用できる。次は Groovy の `settings.gradle` の例。

```groovy
include 'mods:legacy', 'mods:client', 'mods:server'
nodes {
    node("1.21.1", io.github.yuu1111.mcmultiver.Loader.NEOFORGE, "21.1.269", ":mods:legacy")
    node("26.4.1", io.github.yuu1111.mcmultiver.Loader.NEOFORGE, [":mods:client", ":mods:server"])
}
```

`node` が Java toolchain と `nodeMinecraft`・`nodeDependency`（NeoForge または Fabric API の版）を各プロジェクトに設定する。ローダーとその依存、起動、配布先は既存のビルドで設定する。プロジェクトパスの重複やノード間の使い回しはできない。

**共有ソースをコンパイルするのは各ノードの先頭のプロジェクト**。例では `:mods:legacy` と `:mods:client` がルートの `src` から同じ規則でオーバーレイを選び、生成ファクトリーを加え、旧版なら `renameSources` を経てコンパイルする。参照クラスパスは最新の Minecraft 版を使い、同じローダーを優先して、そのノードの実際の共有ソース配置先から取得する。手動生成する依存には `builtBy` 等で生成元を設定する。`switchNode` の選択先にだけ共有ソースを IDE 用に登録し、改名があれば `generateIdeStubs` を実行する。既存プロジェクト独自のソース・リソースはそのまま残すため、共通化・改名するものをルートの `src` に移し、二重登録しない。後続のプロジェクトにも必要な型は、先頭への依存または共有ライブラリで渡す。

`:<ID>` は各プロジェクトの `build`、`test`、`verifyArtifacts` を集約する。検査は `main` と `jar` を照合し、旧版の Fabric Loom remap プラグインを適用した場合は `remapJar` を検査する。ほかのクラスを同梱するときは `verifyArtifacts.classes.from` で検査対象に加える。追加の配布物はタスクとソースセットを作成後、該当プロジェクトのビルドに `multiverArtifacts.verify("testModJar", "testMod")`、再マップ版には `multiverArtifacts.verifyRemapped("remapTestModJar", "testMod")` を指定する。`verifyAll` で全配布物を検査する。

[既存配置の結合試験](../packages/plugin/src/test/java/io/github/yuu1111/mcmultiver/NodePipelineTest.java) は `./gradlew test` で実行し、[生成配置のサンプル](../packages/sample/settings.gradle.kts) は `./gradlew -p packages/sample verifyAll` で検証する。

## 新しい Minecraft 版への対応

1. [MinecraftProfile](../packages/plugin/src/main/java/io/github/yuu1111/mcmultiver/internal/model/MinecraftProfile.java) に JDK、NeoForge と Fabric API の版、Fabric の remap 要否、NeoForge のデータ生成方式（`COMBINED` または `SPLIT`）を登録する。利用側の `nodes` にローダー別の宣言を追加する。
2. 実際の新旧 JAR で名前の変更を照合し、意味とシグネチャが同じものだけリネーム表に加える。
3. 引数や登録の違いは利用側の互換 API に実装して各ノードに割り当てる。継承や起動点の変更はオーバーレイに分ける。
4. 新規チェックアウトから `verifyAll` を実行し、スタブ、クラス版、既存 JAR の差を調べる。各ローダーの実ゲームで起動・操作・終了を確認してから対応範囲を更新する。

## 切替と確認

以下は mc-multiver ルートからの例。Windows では `./gradlew` を `./gradlew.bat` に置き換える。

```sh
./gradlew build
./gradlew test
./gradlew -p packages/sample build
./gradlew -p packages/sample :1.21.1-neoforge:jar
./gradlew -p packages/sample switchNode '-Pmultiver.active=1.21.1-neoforge'
./gradlew -p packages/sample activeNode
./gradlew -p packages/sample switchNode '-Pmultiver.active=26.4.1-neoforge'
```

選択の優先順位は `-Pmultiver.active`、`.multiver/active`、DSL の `active`、先頭ノード。`switchNode` のみ選択を保存する。保存したノードを宣言から外した場合は有効な ID を指定して切り替え直す。`.multiver/` はローカル専用で Git 管理しない。

Gradle を再同期し、IDE のモジュール設定で Java とリソースのルートが選択先にだけ属することを確認する。Gradle Tooling API では `IdeaProject.getModules()` から各 `IdeaModule.getContentRoots()` の `getSourceDirectories()` と `getResourceDirectories()` を調べる。非選択ノードもプロジェクト一覧には残る。非選択側のコンパイルとリソース処理はタスク入力として同じディレクトリを直接参照するため、選択にかかわらず全ノードをビルドできる。

## ファイルオーバーレイ

次の順で `java/` と `resources/` をそれぞれ探索する。同じ相対パスのファイルは最初の 1 つだけを採用する。ディレクトリ全体の置換やファイル内容のマージはしない。

1. `src/node/<ID>/`（例：`src/node/26.4.1-neoforge/`）
2. `src/version/<Minecraft版>/`（例：`src/version/26.4.1/`）
3. `src/loader/<小文字のローダー>/`（例：`src/loader/neoforge/`）
4. `src/main/`

上位ファイルを削除すると下位のファイルに戻る。Java の置換ではパッケージと相対パスを揃える。異なるパスに同じ完全修飾名のクラスを置いても置換しない。active は IDE に公開するルートとスタブの有無を変えるが、ビルド時の優先順位は変えない。IDE によっては下位の同名ソースも表示される。

サンプルでは `assets/hello_multiver/lang/ja_jp.json` を 26.4.1-neoforge で差し替える。`ServerRecipes` は 26.4.1-neoforge 固有の追加ファイルとし、両版で同じ目的を持つ言語データ生成には次の互換 API を使う。

## 利用者が持つ互換 API

`nodes` 内で `compat("契約の完全修飾名")` を宣言し、各 `bind(Minecraft版, Loader, 実装の完全修飾名)` で実装を 1 つ指定する。API は複数宣言できる。契約、実装、呼び出しコードはすべて Mod プロジェクトが持つ。プラグインは Minecraft 固有の互換ライブラリを提供しない。

| 配置 | サンプル |
|---|---|
| `src/main/java/` | [ローダー共通の契約](../packages/sample/src/main/java/example/platform/LoaderInfo.java) |
| `src/loader/neoforge/java/` | [生成イベントの契約](../packages/sample/src/loader/neoforge/java/example/datagen/lang/Translations.java)、[呼び出し元](../packages/sample/src/loader/neoforge/java/example/HelloMultiver.java) |
| `src/loader/fabric/java/` | [Fabric の入口](../packages/sample/src/loader/fabric/java/example/HelloMultiver.java) |
| `src/node/1.21.1-neoforge/java/` | [旧版の登録処理](../packages/sample/src/node/1.21.1-neoforge/java/example/datagen/lang/LegacyTranslations.java) |
| `src/node/26.4.1-neoforge/java/` | [新版の登録処理](../packages/sample/src/node/26.4.1-neoforge/java/example/datagen/lang/ClientTranslations.java) |
| `.multiver/nodes/<ID>/build/generated/compat/java/` | `generateCompat` が出力する `example/datagen/lang/TranslationsBinding.java` |

互換実装も通常のオーバーレイから選ぶ。ローダー固有なら `src/loader/`、版固有なら `src/version/`、両方に依存するなら `src/node/<ID>/java/` に置く。`bind` はファクトリーが生成するインスタンスの型を指定する。生成クラスと同名のクラスは手書きしない。`active` は実装を選ばない。契約の重複、同じ契約とノードの重複、構成対象ノードへの割り当て漏れは設定エラーにする。互換 API を宣言しないプロジェクトには生成タスクを追加しない。

[サンプル設定](../packages/sample/settings.gradle.kts) では、Mod 本体は `Translations.install(bus)` を呼ぶ。共通の契約が `TranslationsBinding.create()` で実装を取得し、言語キー、メッセージ書式、生成時のコールバックを渡す。1.21.1 向けには次のコードを生成する。

```java
package example.datagen.lang;

public final class TranslationsBinding {
    private TranslationsBinding() {}
    public static example.datagen.lang.Translations create() { return new example.datagen.lang.LegacyTranslations(); }
}
```

26.4.1 の `create()` は `new example.datagen.lang.ClientTranslations()` を返す。実行時の版判定、リフレクション、サービス探索はない。ファクトリーはトップレベルの契約と同じパッケージに `<契約名>Binding` として生成する。`create()` は呼ぶたびにインスタンスを作るため、実装にはそこから引数なしで呼べるコンストラクターが必要。実装の存在、可視性、契約への代入可否は Java コンパイラが検査する。引数が必要な処理は利用者の API メソッドで受け取れる。

| 差分 | 1.21.1 | 26.4.1 |
|---|---|---|
| イベント | `GatherDataEvent` | `GatherDataEvent.Client` |
| Provider 登録 | `createProvider` | `addProvider` |
| `LanguageProvider` の引数 | 出力先、Mod ID、言語 | 出力先、言語 |

クライアント専用イベントへの登録と引数の削除は単純な改名ではない。実装側がリスナーを登録し、共通コードにイベントのサブタイプを公開しない。生成コードも通常のコンパイル入力に含め、旧版ではリネーム解析の前に生成する。選択中のノードでは `switchNode` でも生成する。NeoForge では ModDevGradle の IDE 同期にも登録する。Fabric や同期タスクを実行しないクライアントでは `./gradlew -p packages/sample generateCompat` を先に実行する。

### 引数を渡す描画実装

`LoaderInfo.installed(id)` は [NeoForge](../packages/sample/src/loader/neoforge/java/example/platform/NeoForgeInfo.java) では `ModList`、[Fabric](../packages/sample/src/loader/fabric/java/example/platform/FabricInfo.java) では `FabricLoader` に問い合わせる。生成した `LoaderInfoBinding` はノードに対応する片方だけを参照する。

クライアントから [GreetingScreen.create(title, color)](../packages/sample/src/main/java/example/client/screen/GreetingScreen.java) を呼ぶと、生成ファクトリーが実装を選び、`build(Component, int)` が画面を返す。[1.21.1](../packages/sample/src/version/1.21.1/java/example/client/screen/LegacyGreetingScreen.java) は `render` から `super.render` と `drawCenteredString` を呼ぶ。[26.4.1](../packages/sample/src/version/26.4.1/java/example/client/screen/ClientGreetingScreen.java) は `extractRenderState` から `super.extractRenderState` と `centeredText` を呼ぶ。どちらも `new Screen(title)` にタイトルを渡し、色は匿名クラスで保持する。自動で画面を表示せず、専用サーバーの初期化経路からも呼ばない。

生成側の `create()` は引数なしを維持する。画面ごとの値は呼び出し時に決まり、実際にコンストラクターを呼ぶ実装側で検査できる。言語生成のコールバックも同じ方法で渡せる。生成 DSL にコンストラクターの型や式を重ねて宣言する必要はない。実装自身を引数なしで構築できない場合は、引数なしのアダプターを用意し、そのメソッド内で必要な依存を渡す。生成側での依存注入やインスタンスの共有は行わない。

### 置換表と互換 API の使い分け

- **メソッド宣言と override**：1.21.1 の `Screen.render(GuiGraphics, int, int, float)` と 26.4.1 の `Screen.extractRenderState(GuiGraphicsExtractor)` は引数も処理の段階も異なる。名前の置換ではマウス座標や部分 tick の扱いを決められない。実クラスの継承と `@Override` は各実装側に置き、共通の描画処理には必要な情報を契約で渡す。参照だけを変える置換表で宣言を一律に改名しない。
- **パッケージ移動**：実 JAR の `net.minecraft.data.models.ModelProvider` は新版では `net.minecraft.client.data.models.ModelProvider` にあり、両方に `ModelProvider(PackOutput)` がある。単純名が同じなので識別子の末尾だけを変えても import は直らない。現行表は同一パッケージ内の改名に使い、移動した型の import と生成は実装側に置く。純粋な移動を将来表で扱うには、完全修飾参照と import の更新、同名型の衝突処理が必要になる。
- **合併スタブの曖昧さ**：例えば `ResourceKey.createRegistryKey(null)` の新旧オーバーロードを共通 API にそのまま並べない。共通側では文字列など意味の定まる値を 1 種類だけ受け、実装で `ResourceLocation` または `Identifier` に変換してから型の明確な引数を渡す。スタブは実行時の変換や引数の補完を行わない。

## リネーム置換

共有 Java ソースは宣言したノードのうち最も新しい Minecraft 版の API 名で書く。`active` は基準版を変えない。順序は **共有ソース → ファイルオーバーレイ → 生成ファクトリーの追加 → リネーム置換 → ノード別コンパイル**。対象版より新しく基準版以下の境界だけを、版番号の数値順で新しい方から適用する。境界に一致するノードではその境界の新名を維持する。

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

`renameSources` は最新の Minecraft 版に同じローダーがあればそのノードを、なければ最新の版で先に宣言したノードを参照する。参照ノードのコンパイルクラスパスと選択済みソースを JDK の `JavacTask` に渡す。アノテーション処理は実行しない。`Trees` が解決した型、フィールド、メソッドの参照に対し、AST の識別子位置だけを編集する。後述の Mixin 属性以外の文字列、コメント、ローカル変数、別の所有者、異なる記述子は対象外。旧版でしか成立しないオーバーレイがあるため、解析時の未解決名は推測で置換せず、最終的な型検査は対象ノードのコンパイラで行う。構文エラーや複数の置換先がある静的 import では停止する。後者は所有者を明示して呼び出す。

変換結果は `.multiver/nodes/<ID>/build/generated/renames/java/` に相対パスを保って出力する。元ファイルは書き換えない。適用行のないノードは元の入力を直接コンパイルする。旧版だけをビルドする場合も最新のクラスパスを準備する。`multiverReference` は参照先の絶対パスを検索順に記録し、順序だけが変わっても索引を更新する。IDE には編集用の元ソースを公開する。メソッド宣言・override、パッケージ移動、引数や処理の変更は上記の互換 API 側で扱い、リネーム置換では変換しない。インライン分岐は対象外。

### 同梱表と候補の生成

[同梱 TSV](../packages/plugin/src/main/resources/io/github/yuu1111/mcmultiver/renames.tsv) は UTF-8、タブ区切りの `since / kind / owner-or-new-type / new-name / new-descriptor / old-name-or-type`。`type` では名前・記述子の列を `-` とする。IDE 用スタブ、Mixin、AW/AT も同じ表を使う。型 2 件、メソッド 13 件、フィールド 3 件の計 18 件。1.21.11 の `ResourceKey` では同じ名前のフィールドとメソッドを種別で区別する。

[NeoForge 1.21.11](https://docs.neoforged.net/primer/docs/1.21.11/)、[26.1](https://docs.neoforged.net/primer/docs/26.1/)、[26.2](https://docs.neoforged.net/primer/docs/26.2/) の移行ガイドから境界と旧名・新名を確認し、[候補一覧](../scripts/rename_hints.txt) に記入する。26.4.1 の [公式配布情報](https://piston-meta.mojang.com/v1/packages/2e78ccd27d8b41f8450ba452a9d47689ee544578/26.4.1.json) には 1.21.1 と同じ `client_mappings` がなく、ガイドの短い名前だけでは宣言型や引数変更を一意に決められない。`Screen.render` と `extractRenderState` は引数が異なるため含めない。

```sh
./gradlew -p packages/sample build
python scripts/rename_candidates.py packages/sample/.multiver/nodes/1.21.1-neoforge/build/moddev/artifacts/neoforge-21.1.269.jar packages/sample/.multiver/nodes/26.4.1-neoforge/build/moddev/artifacts/minecraft-patched-26.4.1.7-beta.jar scripts/rename_hints.txt > candidates.tsv
```

Fabric API の [1.21.11](https://maven.fabricmc.net/docs/fabric-api-0.141.7+1.21.11/net/fabricmc/fabric/api/networking/v1/PayloadTypeRegistry.html) と [26.1](https://maven.fabricmc.net/docs/fabric-api-0.145.1+26.1/net/fabricmc/fabric/api/networking/v1/PayloadTypeRegistry.html) の境界では、`PayloadTypeRegistry` の送信方向が S2C/C2S から clientbound/serverbound に変わる。play と configuration の計 4 件を確認するには、両版の Fabric API 配布物から `META-INF/jars/fabric-networking-api-v1-*.jar` を取り出し、`python scripts/rename_candidates.py OLD_NETWORKING_JAR NEW_NETWORKING_JAR scripts/fabric_hints.txt` を実行する。Minecraft 用の 14 件とは入力 JAR が異なる。

保存済みのガイドから候補を増やすには `python -B scripts/primer_hints.py OLD_JAR NEW_JAR 26.1 primer.html > unreviewed.txt` を使う。HTML のリスト項目またはテキスト行の `Owner#old -> new` と同一パッケージの `OldType -> NewType` を拾う。短名が一意でない型は除く。出力を人が確認し、必要に応じて宣言側と override 側を別々に記入する。ヒントの形式は `境界 旧完全修飾型名[#旧メンバー] 新型名または新メンバー [method|field]`。

JDK 25 の `javap` を PATH に置くか `--javap` で指定する。`-p -s` で型の入れ替わりと、private を含む宣言の static 有無、型対応を適用した記述子を照合する。一意の対応がない候補があれば非ゼロで終了する。出力は候補であり、意味の一致と中間版の境界をレビューしてから同梱表に反映する。ビルド中の自動取得や自動採用は行わない。

### バージョン更新時の回帰検証

1. Minecraft のリリース情報、各 Maven のメタデータ、Loom と ModDevGradle の対応 Gradle/JDK を確認する。`MinecraftProfile` の各設定と `FabricAdapter` の Fabric Loader 版を見直す。サンプル、ノード選択の試験、CI の座標もそろえる。
2. 旧版と新版のプロファイルを宣言し、`./gradlew -p packages/sample verifyAll` で各版の実 JAR を用意する。NeoForge の `build/moddev/artifacts/` から下記の本体を使い、sources、merged、resources は使わない。Fabric API は配布用の一式を使う。
3. 公式の移行ガイド、Javadoc、前後の版の配布物で改名の境界を確認し、[Minecraft](../scripts/rename_hints.txt) と [Fabric](../scripts/fabric_hints.txt) のヒントを更新する。JDK 25 の `javap` を PATH に置き、次の例の版を置き換えて実行する。

```bash
nodes=packages/sample/.multiver/nodes
api="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1/net.fabricmc.fabric-api/fabric-api"
python3 scripts/check_renames.py \
  "$nodes"/1.20.1-neoforge/build/moddev/artifacts/forge-1.20.1-47.1.106.jar \
  "$nodes"/1.21.1-neoforge/build/moddev/artifacts/neoforge-21.1.269.jar \
  "$nodes"/26.4.1-neoforge/build/moddev/artifacts/minecraft-patched-26.4.1.7-beta.jar \
  "$api"/0.116.19+1.21.1/*/fabric-api-0.116.19+1.21.1.jar \
  "$api"/0.170.1+26.4.1/*/fabric-api-0.170.1+26.4.1.jar \
  --output candidates.tsv
```

4. [照合スクリプト](../scripts/check_renames.py) は Fabric の networking モジュールを一時展開し、Minecraft の隣接 2 区間と Fabric の行を順に再生成する。候補が一意にならない場合や同梱表と差がある場合は失敗する。候補ファイルで同梱表を自動上書きしない。差分を確認し、引数や振る舞いの変更は互換実装に分ける。承認した行だけを同梱表に反映して再照合する。
5. 新しい作業ディレクトリで `verifyAll` を再実行する。旧版 active の `compileMultiverIdeJava`、`datagen verifyAll`、実機の起動と Mixin・AW/AT の適用を確認する。クラスの差分は同じ JDK で生成した更新前の各 JAR と比較する。

## Mixin の文字列ターゲット

`renameSources` は Java のシンボル変換と同じ境界を使う。注釈型を `javac` が解決できたときだけ、次の属性の直接の文字列リテラルとその配列を対象にする。単純名の一致だけでは変換しない。

| `org.spongepowered.asm.mixin` 以下の注釈 | 属性 | 対象 |
|---|---|---|
| `Mixin` | `targets` | 完全修飾クラス名または内部名。`value` のクラスリテラルは通常の型変換で扱う |
| `injection.Inject`、`Redirect`、`ModifyArg`、`ModifyArgs`、`ModifyVariable`、`ModifyConstant`（いずれも `injection` 配下） | `method` | メソッド名、JVM 記述子付きの名前、`Lowner;name(...)R` |
| `injection.At` | `target` | `Lowner;name(...)R`、`Lowner;name:T`、`Lowner;` |

所有者を省略した `method` は直近のクラスの `@Mixin` から対象を得る。名前だけなら解析クラスパスで対象型が直接宣言するメソッドを調べる。オーバーロードの変換先が異なるときは記述子を明記する。複数の対象クラスで異なる名前になるときも処理を止める。通常の文字列、コメント、別パッケージの同名注釈、`id` など対象外の属性、定数参照や連結式は変更しない。エスケープを含むリテラル、テキストブロック、動的セレクター、任意の拡張注釈は対象外。`renameSources` は refmap を生成しない。

[ResourceKeyMixin](../packages/sample/src/main/java/example/mixin/ResourceKeyMixin.java) は `identifier()Lnet/minecraft/resources/Identifier;` の内部で `identifier` フィールドを読む位置に注入する。1.21.1 向けにはメソッド・フィールドとも `location`、型は `ResourceLocation` に変換する。`require = 1` と必須の [Mixin 設定](../packages/sample/src/main/resources/hello_multiver.mixins.json) を使い、`./gradlew -p packages/sample datagen` で各プロセスのハンドラーが `hello_multiver ResourceKey Mixin applied` を出すことを確認する。コンパイルや設定の読み込みだけでは注入成功としない。

## Access Widener と Access Transformer

Mod ルートの `src/main/access/mod.accesswidener`（AW、v1/v2 named）または `src/main/access/accesstransformer.cfg`（AT）を **片方だけ** 置く。両方あれば設定エラー、どちらもなければ生成しない。入力には最新ノードの名前を使う。`./gradlew -p packages/sample generateAccess` で各ノードの `.multiver/nodes/<ID>/build/generated/access/` に `mod.accesswidener` と `META-INF/accesstransformer.cfg` を生成する。所有者、メンバー名と記述子内の型はリネーム表で変換する。NeoForge には生成 AT を ModDevGradle の開発依存生成と `processResources` の両方に渡す。NeoForge の配布 JAR には AT だけを、Fabric には AW だけを収録する。Loom は構成時に AW を読むため、同じ変換で `.multiver/nodes/<ID>/loom-input/mod.accesswidener` を先に用意する。Fabric 1.20.1 と 1.21.1 は開発時に named、配布時に intermediary、26.4.1 はどちらも official を使う。

NeoForge 1.20.1 では開発用 AT に公式名を残し、`jar` で収録するときだけ `namedToSrgMappings` を使ってフィールド名とメソッド名を SRG に変換する。変換後の AT を含む JAR を `reobfJar` に渡す。

| AW | AT |
|---|---|
| `accessible`（クラス・メソッド・フィールド） | `public` |
| `extendable` クラス | `public-f` |
| `extendable` メソッド | `protected-f` |
| `accessible` と `extendable` を同じメソッドに指定 | `public-f` |
| `accessible` と `mutable` を同じフィールドに指定 | `public-f` |

逆方向は非難読化版 Fabric で v2 official、それ以外で v2 named を生成する。AT ではフィールドの記述子が省略されるため、`public net.minecraft.resources.ResourceKey identifier # descriptor=Lnet/minecraft/resources/Identifier;` のように型をコメントで補う。AW から生成する AT にもこのコメントを付ける。省略できるのは対象ノードに適用する表から所有者とフィールド名に対応する型を一意に決められるときだけ。最新ノードは適用行がないので明示が必要。

両形式を生成できない指定は失敗させる。例は `mutable` 単独、`transitive-`、ワイルドカード、`+f`、対応のない可視性、識別不能な同名フィールド。変換するのは明示した規則であり、実クラスのフラグから権限を推測しない。AW が暗黙に所有クラスを公開したり private メソッドに final を付けたりする効果までは再現しない。必要な所有クラスの公開は明記する。コメントの位置や空白は保存しない。

[サンプル AW](../packages/sample/src/main/access/mod.accesswidener) は `ResourceKey` とその `identifier` フィールド・メソッドを公開する。開発用 Minecraft JAR の `javap -p` で、旧版の `location` と新版の `identifier` フィールドがそれぞれ `public final` になり、Mod JAR 内の AT と対応することを確認する。

## 旧版を編集するときの IDE 用スタブ

置換が必要なノードを選択すると、編集用の Java ルートを `multiverIde` ソースセットに割り当てる。`switchNode` は選択の保存前に `generateIdeStubs` を実行する。ModDevGradle の IDE 同期タスクにも登録する。同期タスクを実行しないクライアントや `clean` 後は、次のように明示的に生成してから Gradle を再読込する。

```sh
./gradlew -p packages/sample switchNode '-Pmultiver.active=1.21.1-neoforge'
./gradlew -p packages/sample :1.21.1-neoforge:generateIdeStubs
./gradlew -p packages/sample :1.21.1-neoforge:compileMultiverIdeJava
```

最後のコマンドは置換前のソースを IDE 用クラスパスで検査する任意のタスク。実際の `build` はこの検査に依存しない。`.multiver/nodes/<ID>/build/ide/multiver-stubs/` のクラス群は `multiverIde` のコンパイル専用で、Gradle の IDEA モデルでは `PROVIDED` として旧版 JAR より先に置く。`main` のコンパイル、リネーム解析、実行、datagen、Mod JAR にスタブや IDE 検査の出力は含めない。

### 生成と合併

同梱 TSV に利用者の指定を反映し、対象版と基準版の間の行だけを使う。ASM で両ノードのクラスパスから実クラスを読み、最新側に存在して旧側にない型、または名前と JVM 記述子が一致するメンバーが旧側にない宣言型を選ぶ。最新側の継承、インターフェース、アクセス修飾子、ジェネリック署名、例外宣言などを保つ。旧側にない親型や内部クラスも補う。元のメソッド本体は読み込まず、具象メソッドは実行すると例外になる Java 21 形式のヘッダーを作る。

同じ完全修飾名のクラスを 2 つ並べてもメンバーは合併されない。そこで最新の宣言に、旧版固有の非 private・非 synthetic のメソッドとフィールドを加える。型消去後の名前と引数が同じメソッド、同名フィールドは最新側を優先する。戻り値だけの違いを別のオーバーロードとして表現できないためである。新旧両方の型を引数に取る候補があると IDE の解決結果が実物と異なることがある。例えば `ResourceKey.createRegistryKey(null)` は各版単独ではコンパイルできるが、合併時は `Identifier` と `ResourceLocation` のどちらも選べず曖昧になる。型のある式を使えばこの競合は起きない。実際の対象版での可否は通常の `compileJava` で確認する。

スタブはリネーム対象の API を編集するためのもので、最新の全 API を再現しない。旧版にない任意の引数型や戻り値型まで再帰的に生成するわけではない。最新側で実宣言が見つからない場合は推測で追加しない。

### IDE モデルの確認

旧版選択後、Gradle Tooling API の `IdeaProject` で旧版モジュールのソースルートと `IdeaSingleEntryLibraryDependency` を取得する。`COMPILE` と `PROVIDED` を列挙順のまま使い、サンプルの共通ソース、選択した実装、生成したファクトリーと、`GuiGraphicsExtractor.guiWidth()`、`ResourceKey<?>` の `identifier()` と `location()` を呼ぶ検査用コードを `javac --release 21 -proc:none` でコンパイルする。最新ノードの実 JAR を検査に足したり、検査側で依存順を変えたりしない。

IntelliJ IDEA GUI での目視確認は未実施。Tooling API での依存順とコンパイルだけでは、エディターの補完や再同期時の表示までは保証できない。

スタブ生成は `asm-tree:9.8` に依存し、Java 25（class major 69）を読み、対象プロファイルの Java 版でスタブを出力する。1.21.1 では Java 21（65）になる。Minecraft 側の Java 版が上がるときは daemon と toolchain の変更だけでなく、ASM が新しいクラス形式を読めるか確認する。必要に応じて ASM と Gradle 側の依存を更新し、実 JAR の読み取り、出力バージョン、旧版 IDE コンパイル、配布物への混入防止を再検証する。

## ノード別 datagen

`nodes` で Mod 登録と同じ `modId` を指定すると各ノードに `datagen` を登録する。未指定なら通常のビルドだけを構成する。各起動にはノードの Java toolchain を使う。NeoForge では ModDevGradle を使う。1.20.1 は `runData`（`data`、Java 17）、1.21.1 は `runData`（`data`、Java 21）、26.4.1 は `runData`（`clientData`）と `runServerData`（`serverData`）を別々の Java 25 プロセスで実行する。26.4.1-neoforge の `datagen` は両方を起動する。

Fabric は Loom の server 設定を継承した `runData` を使う。`fabric-api.datagen` を有効にし、Mod ID と出力先をノードごとに指定する。`fabric.mod.json` の `fabric-datagen` に [生成エントリーポイント](../packages/sample/src/loader/fabric/java/example/datagen/HelloDatagen.java) を登録する。

```sh
./gradlew -p packages/sample :1.21.1-neoforge:datagen
./gradlew -p packages/sample :26.4.1-neoforge:runServerData
./gradlew -p packages/sample :26.4.1-neoforge:datagen
./gradlew -p packages/sample :1.21.1-fabric:datagen :26.4.1-fabric:datagen
./gradlew -p packages/sample datagen verifyAll
```

最後のコマンドは全ノードで生成し、それぞれの JAR に収録する。`.multiver/nodes/<ID>/build/` の下で `runData` は `run/datagen/` と `generated/datagen/`、`runServerData` は `run/serverData/` と `generated/serverData/` を作業場所と出力先に使う。生成キャッシュを共有しない。`.cache/` は収録せず、手書きのリソースと生成物が同じパスならビルドを失敗させる。通常の `build` は生成処理を起動せず、すでに存在する生成物を使う。Provider を変更した場合は再生成する。`clean` で生成物も削除される。

検証では `--info` の daemon PID・起動コマンドと、サンプルの生成イベントで出力する `hello_multiver datagen` の PID・Java 版・Java ホームを照合する。全ノードの出力と JAR の `assets/hello_multiver/lang/en_us.json` に対象の Minecraft 版だけが含まれることを確認する。サンプルの `GatherDataEvent.Server` が出力する `data/hello_multiver/recipe/sticks_from_bamboo.json` は 26.4.1-neoforge の JAR だけに収録され、出力ファイルと一致することを確認する。

## 全ノードの検査

```sh
./gradlew -p packages/sample verifyAll --warning-mode fail
```

`verifyAll` は宣言した各ノードの `build`、`test`、`verifyArtifacts` に依存する。サンプルでは [ルートの設定](../packages/sample/build.gradle.kts) でプラグイン本体と任意の連携モジュールの `build` も実行する。他の Mod は mc-multiver 自体のテストには依存しない。JDK を環境変数で指定する場合は `-Dorg.gradle.java.installations.fromEnv=JDK21,JAVA_HOME` を使う。Gradle 10 で廃止予定の `-Porg.gradle.java.installations.fromEnv` は使わない。

各ノードのテストは Mod 直下の `src/test/java`、`src/test/resources` と `src/test/node/<ID>/java`、`src/test/node/<ID>/resources` を併用する。テストにはオーバーレイやリネームを適用しない。同名のクラスを二重定義しないこと。テストフレームワークは Mod 側で選ぶ。サンプルは JUnit でローダーと画面の実装を確認する。

[配布物の検査](../packages/plugin/src/main/java/io/github/yuu1111/mcmultiver/internal/bytecode/VerifyArtifacts.java) は配布タスクの `archiveFile` を直接読む。古い JAR の残る出力ディレクトリを走査しない。重複ファイル、クラスの不足・余分なクラス、内部名とパスの不一致、class major の違い、IDE スタブの不可視注釈、他ノードにだけ割り当てた実装とその内部クラスを拒否する。remap しないノードは本番コンパイル出力と各クラスのバイトも比較する。Fabric 1.20.1・1.21.1 と NeoForge 1.20.1 は remap で参照名が変わるためこのバイト比較から除く。展開した依存クラスを含む fat JAR は想定しない。埋め込み JAR 内部の再帰検査や未登録の実装の意味判定はしない。

### 1.20.1 の配布クライアント

[サンプルの `verifyArtifacts`](../packages/sample/build.gradle.kts) は、配布 JAR 内で `ResourceKey.location` の参照とアクセス規則が一致するかを調べる。Fabric ではフィールド `field_25138` とメソッド `method_29177` を、呼び出し側のバイトコード、AW、Mixin の `@Inject` と `@At` で照合する。NeoForge ではメソッド呼び出しと AT に加え、マニフェストの `MixinConfigs` から[設定](../packages/sample/src/node/1.20.1-neoforge/resources/hello_multiver.mixins.json)をたどり、refmap に `f_135777_` と `m_135782_` への対応があるかを調べる。refmap はサンプルで設定した Mixin のアノテーションプロセッサーが生成する。

両ローダーの配布クライアントで `hello_multiver ResourceKey Mixin applied` と、Fabric では `hello_multiver Fabric AW applied`、NeoForge では `hello_multiver NeoForge AT applied` を確認した。Fabric は公開したフィールドを直接読み、NeoForge は本番環境で `getField("f_135777_")` を使って読み、どちらもメソッドの戻り値と照合する。

同じ起動でゲーム JVM に `-Dhello_multiver.datagen=<出力先>` を渡し、両方で `assets/hello_multiver/lang/en_us.json` の生成を確認した。このシステムプロパティを指定すると、1.20.1 のサンプルが初期化時に言語プロバイダーを直接実行する。Gradle の `datagen` タスクとは別の検証で、配布クライアントの確認には mc-e2e の `scripts/check-production.py` を使う。

## 任意の mc-e2e 連携

Mod のルートの `build.gradle.kts` に `plugins { id("io.github.yuu1111.mcmultiver.e2e") }` を記す。本体はこのプラグインや実機環境に依存しない。`mcE2e` は `verifyAll` から独立しており、明示的に呼ぶたびにゲームを起動する。次は隣に [mc-e2e](https://github.com/yuu1111/mc-e2e/tree/2d55426e09f85bce71ff5272489fa3374d590c22) を配置した例。JDK 25 を PATH と JAVA_HOME に設定する。

```bash
repo="$(cd ../mc-e2e && pwd)"
(cd "$repo" && ./gradlew :packages:fabric:assemble :packages:runner-cli:runnerJar)
./gradlew -p packages/sample mcE2e -PmcE2e.node=26.4.1-fabric \
  -PmcE2e.repoRoot="$repo" \
  -PmcE2e.runnerJar="$repo/packages/runner-cli/build/libs/runner-cli-0.2.0-all.jar" \
  -PmcE2e.scenario="$repo/packages/scenario/examples/title-screen.json"
```

`mcE2e.node` には `1.21.1-fabric` のような登録済みのノード ID を指定する。未登録の ID ならランナーの起動前に `Unknown mcE2e node` と指定値を表示する。

パスは絶対パスか Mod ルートからの相対パス。指定ノードの配布 JAR だけを一時ディレクトリに置き、ランナーの `MCE2E_MODS_DIR` に渡す。終了時に一時コピーを削除し、失敗は Gradle に伝える。結果はランナー側の `artifacts/runs/` に残る。`-PmcE2e.headless=false` でウィンドウを表示する。`-PmcE2e.productionClient=<args>` は本番用起動引数を指定する。旧版 Fabric の named 開発環境だけは `-PmcE2e.devJar=true` を使い、productionClient とは併用しない。ノードに合うゲーム、ローダー、起動引数を用意するのはランナー側であり、ノード ID だけでゲームの版は変わらない。

### CI

[GitHub Actions](../.github/workflows/ci.yml) は Linux 上で JDK 17・21・25 を用意し、空のチェックアウトで `verifyAll` と改名表の照合を実行する。固定コミットの公開ランナーを別ディレクトリに取得し、Xvfb と Mesa Lavapipe で 26.4.1 Fabric のタイトル画面を検証する。権限は `contents: read` のみ。独自のシークレットは不要。Private の GitHub-hosted runner 利用枠が必要。datagen の動作検証は上記の手順で別途行う。

## 単一ビルドの合格条件

サンプルの 6 ノードを、同じ Gradle daemon が管理する 1 回の `verifyAll` で生成できること。設定スクリプトとプラグインは daemon の JVM 上で動く。各ノードの Java toolchain はコンパイラなどの実行環境を選ぶもので、daemon を切り替えるものではない。

1. 追跡ファイルだけを新しいディレクトリに展開する。JDK 17・21・25 を Gradle から検出できるようにし、`JAVA_HOME` は開始前に JDK 25 に設定して最後まで変えない。依存の生成から検証する場合は新しい `GRADLE_USER_HOME` を使う。
2. ルートから `./gradlew -p packages/sample verifyAll --no-build-cache --no-configuration-cache --warning-mode fail --info` を 1 回実行する。`-p packages/sample` は Mod プロジェクトを選択する。ルートの `./gradlew build` の検証対象はプラグイン本体と連携モジュールに限られる。`includeBuild("../..")` は開発中のプラグインの解決用であり、6 ノードはすべて `packages/sample` のサブプロジェクトとする。
3. daemon の PID と JVM バージョン、NeoForge の `createMinecraftArtifacts`、旧版 Fabric の `remapJar`、全ノードの `compileJava`、`jar` の実行結果、`compileJava` の実際のコンパイラを記録する。外部ツールやコンパイラの子 JVM は daemon と区別する。
4. `packages/sample/build/libs` の 6 JAR に `example/HelloMultiver.class` があることを確認する。1.20.1 は Java 17（class major 61）、1.21.1 は Java 21（65）、26.4.1 は Java 25（69）とし、Mod メタデータの Minecraft 要求版も照合する。

ノード別に Gradle を起動した結果の合算は不可。両立しない場合は失敗したタスク、JVM、エラーを記録し、構成変更の判断を待つ。この判定にゲーム起動や datagen は含まない。

## 公式情報

- [Minecraft バージョン一覧](https://piston-meta.mojang.com/mc/game/version_manifest_v2.json)、[1.21.1 の Java 要件](https://piston-meta.mojang.com/v1/packages/467f556e32880aa59b8eb2d209e83d96202cf94a/1.21.1.json)、[26.4.1 の Java 要件](https://piston-meta.mojang.com/v1/packages/2e78ccd27d8b41f8450ba452a9d47689ee544578/26.4.1.json)
- [NeoForge Maven](https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml)、[ModDevGradle](https://plugins.gradle.org/plugin/net.neoforged.moddev)、[Fabric Loader](https://meta.fabricmc.net/v2/versions/loader)
- [Gradle](https://services.gradle.org/versions/current)、[Loom の使い分け](https://docs.fabricmc.net/develop/loom/)、[Loom 配布版](https://maven.fabricmc.net/net/fabricmc/fabric-loom/maven-metadata.xml)、[Fabric API](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/maven-metadata.xml)
