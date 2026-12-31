# mc-multiver

1 つの Java ソースツリーから、Minecraft の版とローダーの組み合わせごとに Mod JAR を作る Gradle Settings プラグインです。名前の違いはリネーム表、処理の違いは Mod 側の互換 API、ファイルごとの差はオーバーレイで扱います。

`packages/plugin` はビルド本体、`packages/e2e` は任意の実ゲーム検証用プラグイン、`packages/sample` は両者を使う独立したサンプルです。

## サンプルを試す

JDK 8・16・17・21・25 をインストールし、`JAVA_HOME` と IDE の Gradle JVM を JDK 25 に設定します。1.10.2・1.11.2・1.12.2・1.13.2・1.14.4・1.15.2・1.16.5 のゲームは Java 8、1.17.1 のゲームは Java 16、JUnit 6 のテストは Java 17 で動きます。初回は依存関係と Minecraft の取得にネットワークが必要です。リポジトリのルートで次を実行してください。

```sh
./gradlew --max-workers=2 -Dorg.gradle.jvmargs=-Xmx2304m -p packages/sample verifyAll
```

Windows では `./gradlew.bat` を使い、PowerShell では `"-Dorg.gradle.jvmargs=-Xmx2304m"` と引用します。13 版・22 ノードのテストと JAR 検査が通ると、配布物が `packages/sample/build/libs/` にそろいます。編集対象を変えるには次を実行し、IDE で Gradle プロジェクトを再読込してください。

```sh
./gradlew -p packages/sample switchNode '-Pmultiver.active=1.21.1-neoforge'
```

`verifyAll` ではゲームやデータ生成を起動しません。言語ファイルやレシピを生成して JAR に含めるには、`./gradlew -p packages/sample datagen verifyAll` を実行してください。

## 自分の Mod に導入する

1.10.2（MinecraftForge 12.18.3.2511）と 1.11.2（13.20.1.2588）は ForgeGradle 2.2-SNAPSHOT と Gradle 2.14 を JDK 8 で実行します。MCP snapshot はそれぞれ `20161111-1.10.2` と `20161220-1.11` です。1.10.2 のメンバー名解決には 1.11.2 Forge の実 JAR を参照するため、1.11.2 Forge と、MCP 変換の基準になる 1.14.4 Forge・Fabric も登録します。両版は [LaunchWrapper 1.12 用アダプター](packages/forge-launchwrapper-1.12-mixin) で、公式 Mixin 0.8.5 とその ASM・Guava をゲーム側から隔離します。`./gradlew -p packages/forge-launchwrapper-1.12-mixin assemble` で起動に必要な JAR がそろいます。

1.12.2（MinecraftForge 14.23.5.2859）は ForgeGradle 3.0.197 と MCP snapshot `20180814-1.12` を使います。1.10.2・1.11.2・1.12.2 では sample の `ResourceLocation.resourcePath` と `getResourcePath()` で AT・Mixin を検証します。3 版とも Fabric、AW、GameTest、`runData` は対象外です。

1.13.2 は MinecraftForge 25.0.223 専用です。ForgeGradle 3.0.197、Gradle 4.9、JDK 8 と MCP snapshot 20180921-1.13 を使います。公式名の配布がないため、1.14.4 の公式名から SRG を介して MCP 名に変換し、[型の移動表](packages/plugin/src/main/resources/io/github/yuu1111/mcmultiver/mcp-1.13.2.tsv) を両版の実 JAR と照合します。

Forge 25 の開発起動と実配布には [専用アダプター](packages/forge-modlauncher-2.1.5-mixin) を使います。公式 Mixin 0.8.5 のエンジンは別のクラスローダーに置き、ModLauncher 2.1.5 の公開サービスから呼び出します。配布用のビルドは `./gradlew -p packages/forge-modlauncher-2.1.5-mixin assemble` です。Forge 25 の userdev にはデータ生成用の起動定義と `GatherDataEvent` がないため、`runData` は提供しません。

1.14.4 は MinecraftForge 28.2.26（ForgeGradle 3.0.197、Gradle 4.9、JDK 8、MCP snapshot 20190719-1.14.3）と Fabric Loader 0.20.1 / API 0.28.5+1.14 に対応します。Forge 28 には Mixin が同梱されないため、実配布の起動時は Gradle で解決した Mixin 0.8.2 と ASM 6.2 の `asm-util`・`asm-analysis` を ModLauncher のクラスパスに追加します。

1.15.2 は MinecraftForge 31.2.57（ForgeGradle 3.0.197、Gradle 4.10.3、JDK 8、MCP snapshot 20200514-1.15.1）と Fabric Loader 0.20.1 / API 0.28.5+1.15 に対応します。1.14.4・1.15.2 の MinecraftForge のメンバー名変換には同じ版の Fabric ノードを公式名の参照先として登録します。sample は 1.13.2・1.14.4・1.15.2 で `ResourceLocation.path` と `getPath()` で AT・AW・Mixin を検証します（1.13.2 は AW 対象外）。1.14.4・1.15.2・1.16.5 の MinecraftForge では開発起動と `runData` が利用できます。例：`./gradlew -p packages/sample :1.14.4-forge:runData`。

1.16.5 の MinecraftForge 36.2.34 は ForgeGradle 5.1.77 を別の Gradle 7.3.3（JDK 17）で実行し、開発用クラスパスと配布用の再難読化に使います。mc-e2e の開発起動用の引数は ForgeGradle のクライアント・サーバー設定から生成します。sample の言語ファイルは `./gradlew -p packages/sample :1.16.5-forge:runData` で生成できます。Fabric は Loader 0.20.1 と API 0.42.0+1.16 を使います。両ノードとも共通ソースのうち対応する構文と標準 API をビルド時に Java 8 向けに変換します。任意の新しい Java API を利用できるわけではありません。

ビルドする Minecraft の版とローダーの組み合わせを `nodes` に登録します。各組み合わせをノードと呼びます。Fabric は 1.14.4・1.15.2・1.16.5・1.17.1・1.18.2・1.19.2・1.20.1・1.21.1・26.4.1 に対応します。Forge 系は 1.10.2・1.11.2・1.12.2・1.13.2・1.14.4・1.15.2・1.16.5・1.17.1・1.18.2・1.19.2 では MinecraftForge（`Loader.FORGE`）、1.20.1 では NeoForged の旧版配布 47.1.106、1.21.1・26.4.1 では NeoForge（いずれも `Loader.NEOFORGE`）を使います。既定の依存版と Java の版は [minecraft.properties](packages/plugin/src/main/resources/io/github/yuu1111/mcmultiver/minecraft.properties) にあります。

Gradle 9.9.4 を使い、Mod プロジェクトと `mc-multiver` を同じディレクトリの下に置きます。Mod 側の `settings.gradle.kts` に次のように記述します。

```kotlin
import io.github.yuu1111.mcmultiver.Loader

pluginManagement {
    includeBuild("../mc-multiver") { name = "mc-multiver" }
    repositories {
        maven("https://maven.fabricmc.net/") { content { includeGroupByRegex("net[.]fabricmc.*") } }
        gradlePluginPortal()
        maven("https://maven.neoforged.net/releases")
    }
}

plugins { id("io.github.yuu1111.mcmultiver") }

rootProject.name = "my-mod"
nodes {
    modId = "my_mod"
    baseVersion = "26.4.1"
    node("1.21.1", Loader.NEOFORGE)
    node("26.4.1", Loader.FABRIC)
    active = "26.4.1-fabric"
}
```

共通コードは `src/main/java` に、共通リソースは `src/main/resources` に置きます。ローダー別の起動クラスと Mod 情報は [起動クラス](packages/sample/src/main/java/example) と [Mod 情報](packages/sample/src/main/resources) の例を参照してください。

名前だけが違う API は `renames` で指定できます。引数や処理が異なる場合は、[サンプルの設定](packages/sample/settings.gradle.kts)の `compat` と `bind` のように共通のインターフェースにノードごとの実装を割り当てます。

トップレベルの型がパッケージを移った場合も、`renames { since("1.21.1") { type("oldpkg.Widget", "newpkg.Widget") } }` のように旧版と新版の完全修飾名を順に指定します。旧版向けの変換では `import newpkg.Widget;` とコード中の `newpkg.Widget` を `oldpkg.Widget` に書き換えます。パッケージ全体の `import newpkg.*;` は書き換えないため、移動する型は個別にインポートしてください。

Mod 側で `./gradlew verifyAll` を実行すると、各ノードのビルド、テスト、編集用スタブの混入などの検査を行います。配布用 JAR の出力先は `build/libs/<プロジェクト名>-<ノード ID>.jar` です。

### 基準版と実装を選ぶ

`baseVersion` は登録済みの版から選びます。共通コードはこの版の API で書きます。サンプルの基準は、画面とデータ生成に新しい API を使う 26.4.1 です。`active` は編集用ノードの指定で、基準版は変えません。

1. 名前だけが違うときはリネーム表を使います。基準より古い版と新しい版のどちらにも変換できます。
2. 動作が違うときは共通インターフェースと版別の実装に分けます。たとえば `example.client.screen.GreetingScreen` の実装は `example/v1_21_1/client/screen/GreetingScreenImpl.java` に置きます。実装は `public` とし、共通コードは `GreetingScreenBinding.create()` が返すインターフェースだけを使います。
3. Mixin の宣言など、インターフェースで分離できない部分だけをメソッド単位で置き換えます。
4. 起動クラスや継承元ごと変わる場合に限り、型全体を置き換えます。

`modules` はノードごとに、先に選ぶモジュールから順に列挙します。省略時はその版のモジュールだけです。たとえば `modules("1.20.1", Loader.FABRIC, listOf("v1_20_1_fabric", "v1_21_1"))` は、この二つを共通コードに重ねます。版の大小から適用先を推測しません。版の後にはローダーや用途を表す小文字英数字の名前を一つ付けられます。

`nodes` で `sourcePackage("example")` を指定すると、Java は `example/common/役割` または `example/v1_20_1/役割` のように配置します。`v1_20_1_fabric` の選択対象は `example/v1_20_1/fabric/役割` です。リソースと access も版の直下で選択名を分けます。`roleModules` は追加ソースセットを `multiverArtifacts.sources` で取り込むときだけ、指定ロールの選択順を上書きします。実装クラスは版付きの完全修飾名を保ち、選んだものだけをコンパイルします。通常の型とリソースではモジュール名を取り除きます。リネームの起点は、型全体を書いたモジュールの版です。成果物の出力先はルートの `build/<プロジェクトパス>/` です。たとえばサンプルの Fabric ノードは `packages/sample/build/26.4.1-fabric/` に出力します。

### 配置の検査

未登録の版、パッケージと配置の不一致、実装名の誤り、選択漏れはビルドエラーです。ローダー区画はその版で存在する名前を使います。たとえば 1.20.1 は `neoforge`、1.19.2 は `forge` です。複数ローダーが共有する処理には `fml` などの用途名を使えます。

### メソッドだけを置き換える

`src/main/java/example/common/View.java` の差分を `src/main/java/example/v1_20_1/ViewMethods.java` に書きます。差分にはメソッドと追加する import だけを置きます。

```java
package example.v1_20_1;

class ViewMethods {
    int width(Window window) {
        return window.getWidth();
    }
}
```

`composeSources` はリネームの前に、同名のメソッドをアノテーション・引数ごと置き換え、存在しないメソッドは追加します。名前が衝突するオーバーロードやフィールド、コンストラクターは指定できません。合成後に参照のない型の明示的な import は取り除きます。static import とワイルドカード import は残します。共通側から優先順位の高い順へ合成します。途中で型全体を置き換えると、それ以前の差分は引き継ぎません。同じモジュールで同じ型の全文とメソッド差分を併用することはできません。


差分の型にアノテーションを書くと、合成先の型アノテーション一式を置換します。省略時は維持します。イベント購読先や対象環境だけが異なる場合に使えます。クラスで本体のない `;` 終端のメソッドを指定すると、既存の本体を残して宣言だけを差し替えます。宣言には修飾子・引数・メソッドのアノテーションも含めます。引数名は本体から参照できる名前にしてください。インターフェースの抽象メソッドは従来どおり宣言全体を置換します。

```java
@Subscribe(bus = Bus.CLIENT)
class HooksMethods {
    @OnEvent
    public static void setup(ClientEvent event);
}
```

### 既存のプロジェクトにソースを割り当てる

既存の Java プロジェクトごとに取り込むソースを変えるには、プロジェクトパスとロール名のリストを対応付けます。次は Groovy の `settings.gradle` で、プラグインを適用した後の設定例です。冒頭に `import io.github.yuu1111.mcmultiver.Loader` を置きます。

```groovy
include "client", "server"
nodes {
    baseVersion = "1.21.1"
    node("1.21.1", Loader.FABRIC, [
        ":client": ["shared", "client"],
        ":server": ["shared", "server"]
    ])
}
```

両方の JAR に入れるコードは `shared/src/main/java` に、サーバー専用のリソースは `server/src/main/resources` に置きます。各ロールの起点から同じ優先順を適用し、ロール間の相対パス衝突はエラーにします。

ロールごとにソースを別の場所に置くには、同じ `nodes` ブロックに次の指定を追加します。

```groovy
roleSource("client", "packages/agents/agent-client/src")
```

この例では、すべてのノードで `client` の起点が `client/src` から `packages/agents/agent-client/src` に変わります。共通の Java ファイルは新しい起点の `main/java` に置きます。リソースとメソッド差分 にも同じ起点と優先順を使います。`shared` と `server` の起点は変わりません。

`roleSource` には `node` で割り当てるロール名と、ルートプロジェクトからの相対パスを指定します。指定先はルート内の既存ディレクトリに限ります。同じロールに複数の起点は指定できません。

この形式では、各プロジェクト自身のソースは残し、ルートからは指定したロールだけを取り込みます。`compat` のバインディングはマップの先頭のプロジェクトだけで生成するため、例では `:client` に API と実装を割り当てます。Kotlin DSL では `mapOf(":client" to listOf("shared", "client"), ":server" to listOf("shared", "server"))` を渡します。依存バージョンを上書きするときは、ローダーとマップの間に文字列で指定します。

ロールを使わずに `node("1.21.1", Loader.FABRIC, [":client", ":server"])` または `node("1.21.1", Loader.FABRIC, "0.116.19+1.21.1", ":client", ":server")` と書くと、先頭のプロジェクトだけがルートの通常の `src` からオーバーレイを取り込みます。

`nodes` 内の `forgeLoader(version)` はカタログの配布元に応じて `Loader.FORGE` または `Loader.NEOFORGE` を返します。既存プロジェクトには `nodeMinecraft`、`nodeLoader`（小文字の ID）、`nodeDependency`、Forge 系にはさらに `nodeLoaderMajor`（文字列）を公開します。

対象ノードを先に宣言し、`compat` でノードごとに実装を割り当てます。単一版の全ローダーには `bindVersion`、ローダー別には `bind` を使います。対象なし、未割り当て、二重登録はエラーです。

```kotlin
compat("example.client.screen.GreetingScreen") {
    bind("1.21.1", Loader.NEOFORGE, "example.client.screen.v1_21_1.GreetingScreenImpl")
    bind("26.4.1", Loader.FABRIC, "example.client.screen.v26_4_1.GreetingScreenImpl")
}
```

## CI と同じ検証をローカルで実行する

Ubuntu 24.04 で Python 3 と上記の JDK を用意し、`PATH` の `java` と `javap` に JDK 25 を使います。Gradle が JDK 8・16・17・21 を検出できない場合は `JAVA_HOME_8_X64`、`JAVA_HOME_16_X64`、`JAVA_HOME_17_X64` と `JAVA_HOME_21_X64` を設定してください。

次のコマンドは、このリポジトリのルートで初回に実行します。`build/mc-e2e` には [CI](.github/workflows/ci.yml) と同じコミットを取得します。

```sh
git clone --no-checkout https://github.com/yuu1111/mc-e2e.git build/mc-e2e
git -C build/mc-e2e checkout --detach "$(awk '/ref: [0-9a-f]+$/ { print $2; exit }' .github/workflows/ci.yml)"
```

通常の CI では 22 ノードのビルド・検査とリネーム表の照合を行い、実ゲームは代表の 26.4.1 Fabric だけを起動します。`python3 scripts/ci.py` はビルドと描画環境の準備、リネーム照合と runner のビルドをそれぞれ並行して実行します。全工程の成功が必要です。`e2e` では `sudo apt-get` で Mesa、Xvfb、xauth をインストールします。APT は再試行せず、通信のタイムアウトは 30 秒、更新・インストールはそれぞれ 180 秒で打ち切ります。ゲームを起動しない場合は最初の 2 つだけを順に実行してください。

| コマンド | 検証内容 |
| --- | --- |
| `python3 scripts/ci.py verify` | 両プラグインとサンプルのビルド、テスト、22 個の配布 JAR の検査 |
| `python3 scripts/ci.py renames` | `verify` で取得した Minecraft と Fabric API の JAR を使い、リネーム表を照合 |
| `python3 scripts/ci.py e2e` | `mc-e2e` をビルドし、ソフトウェア Vulkan と Xvfb で Fabric 26.4.1 のタイトル画面を検証 |

リネーム候補のヒントは `scripts/renames/` の `minecraft.txt` と `fabric.txt` に追記します。`since` を境にカタログの前後の版を選び、実 JAR から再生成した行と内蔵表を比較します。

## ライセンス

本体とサンプルは [MIT](LICENSE) です。Gradle Wrapper は [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) に従います。Minecraft 本体やローダーは同梱しません。
