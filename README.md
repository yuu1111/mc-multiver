# mc-multiver

1 つの Java ソースツリーから、Minecraft の版とローダーの組み合わせごとに Mod JAR を作る Gradle Settings プラグインです。名前の違いはリネーム表、処理の違いは Mod 側の互換 API、ファイルごとの差はオーバーレイで扱います。

## サンプルを試す

JDK 17・21・25 をインストールし、`JAVA_HOME` と IDE の Gradle JVM を JDK 25 に設定します。初回は依存関係と Minecraft の取得にネットワークが必要です。リポジトリのルートで次を実行してください。

```sh
./gradlew -p packages/sample verifyAll
```

Windows では `./gradlew.bat` を使います。6 ノードのテストと JAR 検査が通ると、配布物が `packages/sample/build/libs/` にそろいます。編集対象を変えるには次を実行し、IDE で Gradle プロジェクトを再読込してください。

```sh
./gradlew -p packages/sample switchNode '-Pmultiver.active=1.21.1-neoforge'
```

`verifyAll` ではゲームやデータ生成を起動しません。言語ファイルやレシピを生成して JAR に含めるには、`./gradlew -p packages/sample datagen verifyAll` を実行してください。

## 自分の Mod に導入する

Minecraft 1.20.1・1.21.1・26.4.1 と NeoForge・Fabric の組み合わせから、ビルドするものだけを `nodes` に登録します。各組み合わせをノードと呼びます。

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

`nodes` に `versionGroup("legacy", listOf("1.20.1", "1.21.1"))` を追加すると、登録した両版のノードで `src/version-group/legacy/java` と `src/version-group/legacy/resources` を使えます。グループの宣言だけではノードを作りません。同じ版を複数のグループに登録すると設定エラーになります。

既定では、リネームの参照先は全ノードの最新版です。`versionGroup` の宣言後に `nodes.referenceGroup("legacy")` を指定すると、`legacy` のノードでは `node`・`version`・`version-group` で選ばれた Java ファイルがグループ内の登録済み最新版を参照します。たとえば 1.20.1 と 1.21.1 のグループなら、前者には 1.20.1 より後から 1.21.1 までの規則だけを適用します。`main`・`loader` は全ノードの最新版を参照します。メソッド差分は合成先の Java ファイルと同じ参照版を使います。

`java` または `resources` 以下の相対パスが同じ場合、次の順で最初に見つかったファイルを使います。

1. `src/node/<ノード ID>`
2. `src/version/<Minecraft 版>`
3. `src/version-group/<グループ名>`
4. `src/loader/<ローダー名>`
5. `src/main`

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

`composeSources` はリネームの前に、同名のメソッドをアノテーション・引数ごと置き換え、存在しないメソッドは追加します。名前が衝突するオーバーロードやフィールド、コンストラクターは指定できません。元の import は残るため、版固有の型は差分で import するか完全修飾名を使います。上記の優先順で最初の `methods` ファイルだけが適用され、より優先度の高い `java` ファイルがあればそちらが全体を置き換えます。同じ階層の同じ型に両方は指定できません。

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
    versionGroup("legacy", ["1.20.1", "1.21.1"])
    node("1.21.1", Loader.FABRIC, [
        ":client": ["shared", "client"],
        ":server": ["shared", "server"]
    ])
}
```

両方の JAR に入れるコードは `src/role/shared/main/java` に、旧版のサーバーだけで使うリソースは `src/role/server/version-group/legacy/resources` に置きます。各ロールでは `src` を `src/role/<ロール名>` に読み替えて上記の優先順を適用します。別のロールと同じ相対パスのファイルを同じプロジェクトに割り当てるとビルドに失敗します。

この形式では、各プロジェクト自身のソースは残し、ルートからは指定したロールだけを取り込みます。`compat` のバインディングはマップの先頭のプロジェクトだけで生成するため、例では `:client` に API と実装を割り当てます。Kotlin DSL では `mapOf(":client" to listOf("shared", "client"), ":server" to listOf("shared", "server"))` を渡します。依存バージョンを上書きするときは、ローダーとマップの間に文字列で指定します。

ロールを使わずに `node("1.21.1", Loader.FABRIC, [":client", ":server"])` または `node("1.21.1", Loader.FABRIC, "0.116.19+1.21.1", ":client", ":server")` と書くと、先頭のプロジェクトだけがルートの通常の `src` からオーバーレイを取り込みます。

## CI と同じ検証をローカルで実行する

Ubuntu 24.04 で Python 3 と上記の JDK を用意し、`PATH` の `java` と `javap` に JDK 25 を使います。Gradle が JDK 17・21 を検出できない場合は `JAVA_HOME_17_X64` と `JAVA_HOME_21_X64` を設定してください。

次のコマンドは、このリポジトリのルートで初回に実行します。`build/mc-e2e` には [CI](.github/workflows/ci.yml) と同じコミットを取得します。

```sh
git clone --no-checkout https://github.com/yuu1111/mc-e2e.git build/mc-e2e
git -C build/mc-e2e checkout --detach 2d55426e09f85bce71ff5272489fa3374d590c22
```

`python3 scripts/ci.py` は次の検証を順に実行し、失敗した時点で停止します。`e2e` では `sudo apt-get` で Mesa、Xvfb、xauth をインストールします。ゲームを起動しない場合は最初の 2 つだけを順に実行してください。

| コマンド | 検証内容 |
| --- | --- |
| `python3 scripts/ci.py verify` | 両プラグインとサンプルのビルド、テスト、6 個の配布 JAR の検査 |
| `python3 scripts/ci.py renames` | `verify` で取得した Minecraft と Fabric API の JAR を使い、リネーム表を照合 |
| `python3 scripts/ci.py e2e` | `mc-e2e` をビルドし、ソフトウェア Vulkan と Xvfb で Fabric 26.4.1 のタイトル画面を検証 |

## ライセンス

本体とサンプルは [MIT](LICENSE) です。Gradle Wrapper は [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) に従います。Minecraft 本体やローダーは同梱しません。
