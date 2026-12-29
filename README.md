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

通常の `verifyAll` はデータ生成を起動しません。言語ファイルやレシピを生成して JAR に含めるには、`./gradlew -p packages/sample datagen verifyAll` を実行してください。

1.20.1 のサンプルでは、Fabric と NeoForge の配布クライアントで Mixin の注入、非公開フィールドへのアクセス、言語ファイルの生成を確認しました。`verifyAll` はゲームを起動しません。[配布 JAR の検査項目と起動時の確認方法](docs/spec.md#1201-の配布クライアント)を参照してください。

## 対応範囲

Minecraft **1.20.1・1.21.1・26.4.1** と **NeoForge・Fabric** の 6 通りに対応します。任意のバージョンへの自動移植やインライン条件分岐の変換は行いません。編集用スタブはすべての API 差を補うものではありません。

[仕様・導入・差分の選び方](docs/spec.md) · [ノード設定例](packages/sample/settings.gradle.kts)

## ライセンス

本体とサンプルは [MIT](LICENSE) です。Gradle Wrapper は [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) に従います。Minecraft 本体やローダーは同梱しません。
