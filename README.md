# mc-multiver

1 つの Java ソースツリーから、Minecraft の版とローダーの組み合わせごとに Mod JAR を作る Gradle Settings プラグインです。名前の違いはリネーム表、処理の違いは Mod 側の互換 API、ファイルごとの差はオーバーレイで扱います。

`packages/plugin` はビルド本体、`packages/e2e` は任意の実ゲーム検証用プラグイン、`packages/sample` は両者を使う独立したサンプルです。

## サンプルを試す

JDK 16・17・21・25 をインストールし、`JAVA_HOME` と IDE の Gradle JVM を JDK 25 に設定します。1.17.1 のゲームは Java 16、JUnit 6 のテストは Java 17 で動きます。初回は依存関係と Minecraft の取得にネットワークが必要です。リポジトリのルートで次を実行してください。

```sh
./gradlew -p packages/sample verifyAll
```

Windows では `./gradlew.bat` を使います。12 ノードのテストと JAR 検査が通ると、配布物が `packages/sample/build/libs/` にそろいます。編集対象を変えるには次を実行し、IDE で Gradle プロジェクトを再読込してください。

```sh
./gradlew -p packages/sample switchNode '-Pmultiver.active=1.21.1-neoforge'
```

`verifyAll` ではゲームやデータ生成を起動しません。言語ファイルやレシピを生成して JAR に含めるには、`./gradlew -p packages/sample datagen verifyAll` を実行してください。

## 自分の Mod に導入する

ビルドする Minecraft の版とローダーの組み合わせを `nodes` に登録します。各組み合わせをノードと呼びます。Fabric は 1.17.1・1.18.2・1.19.2・1.20.1・1.21.1・26.4.1 に対応します。Forge 系は 1.17.1・1.18.2・1.19.2 では MinecraftForge（`Loader.FORGE`）、1.20.1 では NeoForged の旧版配布、1.21.1・26.4.1 では NeoForge（いずれも `Loader.NEOFORGE`）を使います。既定の依存版と Java の版は [minecraft.properties](packages/plugin/src/main/resources/io/github/yuu1111/mcmultiver/minecraft.properties) にあります。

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
    node("1.21.1", Loader.NEOFORGE)
    node("26.4.1", Loader.FABRIC)
    active = "26.4.1-fabric"
}
```

共通コードは `src/main/java` に、共通リソースは `src/main/resources` に置きます。ローダー別の起動クラスと Mod 情報は [Fabric](packages/sample/src/loader/fabric) と [NeoForge](packages/sample/src/loader/neoforge) の例を参照してください。

名前だけが違う API は `renames` で指定できます。引数や処理が異なる場合は、[サンプルの設定](packages/sample/settings.gradle.kts)の `compat` と `bind` のように共通のインターフェースにノードごとの実装を割り当てます。

トップレベルの型がパッケージを移った場合も、`renames { since("1.21.1") { type("oldpkg.Widget", "newpkg.Widget") } }` のように旧版と新版の完全修飾名を順に指定します。旧版向けの変換では `import newpkg.Widget;` とコード中の `newpkg.Widget` を `oldpkg.Widget` に書き換えます。パッケージ全体の `import newpkg.*;` は書き換えないため、移動する型は個別にインポートしてください。

Mod 側で `./gradlew verifyAll` を実行すると、各ノードのビルド、テスト、編集用スタブの混入などの検査を行います。配布用 JAR の出力先は `build/libs/<プロジェクト名>-<ノード ID>.jar` です。

### 複数の版で差分を共有する

`nodes` に `versionGroup("mc1201To1211", listOf("1.20.1", "1.21.1"))` を追加すると、登録した両版のノードで `src/version-group/mc1201To1211/java` と `src/version-group/mc1201To1211/resources` を使えます。グループの宣言だけではノードを作りません。同じ版を複数の最上位グループに登録すると設定エラーになります。

既定では、リネームの参照先は全ノードの最新版です。`versionGroup` の宣言後に `nodes.referenceGroup("mc1201To1211")` を指定すると、`mc1201To1211` のノードでは `node`・`version`・`version-group` で選ばれた Java ファイルがグループ内の登録済み最新版を参照します。たとえば 1.20.1 と 1.21.1 のグループなら、前者には 1.20.1 より後から 1.21.1 までの規則だけを適用します。`main`・`loader` は全ノードの最新版を参照します。メソッド差分は合成先の Java ファイルと同じ参照版を使います。

サブグループはさらに入れ子にできます。親に含まれる版を選び、兄弟のサブグループ間では版が重ならないようにします。次は Groovy DSL の例です。

```groovy
nodes {
    versionGroup("mc1171To1211", ["1.17.1", "1.18.2", "1.19.2", "1.20.1", "1.21.1"])
    versionSubgroup("mc1171To1201", "mc1171To1211", ["1.17.1", "1.18.2", "1.19.2", "1.20.1"])
    versionSubgroup("mc1171To1192", "mc1171To1201", ["1.17.1", "1.18.2", "1.19.2"])
    referenceGroup("mc1171To1211")
}
```

`src/version-group/mc1171To1201` と `src/version-group/mc1171To1192` に置いたソースは最上位の `mc1171To1211` の参照版を引き継ぎます。

`java` または `resources` 以下の相対パスが同じ場合、次の順で最初に見つかったファイルを使います。

1. `src/node/<ノード ID>`
2. `src/version/<Minecraft 版>`
3. `src/version-group/<サブグループ名>`（最も深いものから親へ）
4. `src/version-group/<グループ名>`
5. `src/loader/<ローダー名>`
6. `src/main`

各グループでは、直下よりも `loader/<ローダー名>` 以下を優先します。Forge は `loader/forge`、`loader/neoforge` の順に探します。たとえばサンプルの [1.17.1～1.20.1 の起動クラス](packages/sample/src/version-group/mc1171To1201/loader/neoforge/java/example/HelloMultiver.java) は MinecraftForge 1.17.1・1.18.2・1.19.2 と NeoForged 1.20.1 で共有します。

### メソッドだけを置き換える

たとえば `src/main/java/example/View.java` の一部だけが異なる場合は、`src/version/1.20.1/methods/example/View.java` に同じパッケージ・型名のクラスまたはインターフェースを書きます。`methods` には差分のメソッドと追加の import だけを置きます。ロール別でも同様です。

```java
package example;

class View {
    int width(Window window) {
        return window.getWidth();
    }
}
```

`composeSources` はリネームの前に、同名のメソッドをアノテーション・引数ごと置き換え、存在しないメソッドは追加します。名前が衝突するオーバーロードやフィールド、コンストラクターは指定できません。合成後に参照のない型の明示的な import は取り除きます。static import とワイルドカード import は残します。通常は上記の優先順で最初の `methods` ファイルだけが適用され、より優先度の高い `java` ファイルがあればそちらが全体を置き換えます。同じ階層の同じ型に両方は指定できません。

`version/<版>/methods` またはサブグループの `methods` が選ばれた場合は、親側のサブグループの差分から順に合成します。上の例では `mc1171To1201`、`mc1171To1192`、個別版の順です。途中に同じ型の `java` があれば、それより親側の差分は使いません。

`methods` の型にアノテーションを書くと、合成先の型アノテーション一式を置換します。省略時は維持します。イベント購読先や対象環境だけが異なる場合に使えます。クラスで本体のない `;` 終端のメソッドを指定すると、既存の本体を残して宣言だけを差し替えます。宣言には修飾子・引数・メソッドのアノテーションも含めます。引数名は本体から参照できる名前にしてください。インターフェースの抽象メソッドは従来どおり宣言全体を置換します。

```java
@Subscribe(bus = Bus.CLIENT)
class Hooks {
    @OnEvent
    public static void setup(ClientEvent event);
}
```

### 既存のプロジェクトにソースを割り当てる

既存の Java プロジェクトごとに取り込むソースを変えるには、プロジェクトパスとロール名のリストを対応付けます。次は Groovy の `settings.gradle` で、プラグインを適用した後の設定例です。冒頭に `import io.github.yuu1111.mcmultiver.Loader` を置きます。

```groovy
include "client", "server"
nodes {
    versionGroup("mc1201To1211", ["1.20.1", "1.21.1"])
    node("1.21.1", Loader.FABRIC, [
        ":client": ["shared", "client"],
        ":server": ["shared", "server"]
    ])
}
```

両方の JAR に入れるコードは `src/role/shared/main/java` に、1.20.1 と 1.21.1 のサーバーだけで使うリソースは `src/role/server/version-group/mc1201To1211/resources` に置きます。各ロールでは `src` を `src/role/<ロール名>` に読み替えて上記の優先順を適用します。別のロールと同じ相対パスのファイルを同じプロジェクトに割り当てるとビルドに失敗します。

ロールごとにソースを別の場所に置くには、同じ `nodes` ブロックに次の指定を追加します。

```groovy
roleSource("client", "packages/agents/agent-client/src/multiver")
```

この例では、すべてのノードで `client` の起点が `src/role/client` から `packages/agents/agent-client/src/multiver` に変わります。共通の Java ファイルは新しい起点の `main/java` に置きます。`resources` と `methods` にも同じ起点と優先順を使います。`shared` と `server` の起点は変わりません。

`roleSource` には `node` で割り当てるロール名と、ルートプロジェクトからの相対パスを指定します。指定先はルート内の既存ディレクトリに限ります。同じロールに複数の起点は指定できません。

この形式では、各プロジェクト自身のソースは残し、ルートからは指定したロールだけを取り込みます。`compat` のバインディングはマップの先頭のプロジェクトだけで生成するため、例では `:client` に API と実装を割り当てます。Kotlin DSL では `mapOf(":client" to listOf("shared", "client"), ":server" to listOf("shared", "server"))` を渡します。依存バージョンを上書きするときは、ローダーとマップの間に文字列で指定します。

ロールを使わずに `node("1.21.1", Loader.FABRIC, [":client", ":server"])` または `node("1.21.1", Loader.FABRIC, "0.116.19+1.21.1", ":client", ":server")` と書くと、先頭のプロジェクトだけがルートの通常の `src` からオーバーレイを取り込みます。

`nodes` 内の `forgeLoader(version)` はカタログの配布元に応じて `Loader.FORGE` または `Loader.NEOFORGE` を返します。既存プロジェクトには `nodeMinecraft`、`nodeLoader`（小文字の ID）、`nodeDependency`、Forge 系にはさらに `nodeLoaderMajor`（文字列）を公開します。

同じ実装を複数のローダーで使うときは、対象のノードとグループを先に宣言し、`compat` でまとめて指定します。`bindGroup` は子グループも含み、`bindVersion` はその版の全ローダーを対象にします。対象なしと二重登録はエラーです。ローダーごとに異なる実装には `bind` を使います。

```kotlin
compat("example.client.screen.GreetingScreen") {
    bindGroup("mc1171To1201", "example.client.screen.LegacyGreetingScreen")
    bindVersion("1.21.1", "example.client.screen.LegacyGreetingScreen")
    bindVersion("26.4.1", "example.client.screen.ClientGreetingScreen")
}
```

## CI と同じ検証をローカルで実行する

Ubuntu 24.04 で Python 3 と上記の JDK を用意し、`PATH` の `java` と `javap` に JDK 25 を使います。Gradle が JDK 16・17・21 を検出できない場合は `JAVA_HOME_16_X64`、`JAVA_HOME_17_X64` と `JAVA_HOME_21_X64` を設定してください。

次のコマンドは、このリポジトリのルートで初回に実行します。`build/mc-e2e` には [CI](.github/workflows/ci.yml) と同じコミットを取得します。

```sh
git clone --no-checkout https://github.com/yuu1111/mc-e2e.git build/mc-e2e
git -C build/mc-e2e checkout --detach 055c919098b81096bb4a5efba845c7d9ea72ad11
```

通常の CI では 12 ノードのビルド・検査とリネーム表の照合を行い、実ゲームは代表の 26.4.1 Fabric だけを起動します。`python3 scripts/ci.py` は次の検証を順に実行し、失敗した時点で停止します。`e2e` では `sudo apt-get` で Mesa、Xvfb、xauth をインストールします。APT は再試行せず、通信のタイムアウトは 30 秒、更新・インストールはそれぞれ 180 秒で打ち切ります。ゲームを起動しない場合は最初の 2 つだけを順に実行してください。

| コマンド | 検証内容 |
| --- | --- |
| `python3 scripts/ci.py verify` | 両プラグインとサンプルのビルド、テスト、12 個の配布 JAR の検査 |
| `python3 scripts/ci.py renames` | `verify` で取得した Minecraft と Fabric API の JAR を使い、リネーム表を照合 |
| `python3 scripts/ci.py e2e` | `mc-e2e` をビルドし、ソフトウェア Vulkan と Xvfb で Fabric 26.4.1 のタイトル画面を検証 |

リネーム候補のヒントは `scripts/renames/` の `minecraft.txt` と `fabric.txt` に追記します。`since` を境にカタログの前後の版を選び、実 JAR から再生成した行と内蔵表を比較します。

## ライセンス

本体とサンプルは [MIT](LICENSE) です。Gradle Wrapper は [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) に従います。Minecraft 本体やローダーは同梱しません。
