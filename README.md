# Paper 1.21.11 セキュリティ修正版

Minecraft 1.21.11 向けの [PaperMC/Paper](https://github.com/PaperMC/Paper) フォークです。1.21.11 用のプラグイン API を維持しながら、依存ライブラリの更新と、ログイン・コマンド補完・管理 API・RCON のリソース消費を抑える修正を加えています。上流での 1.21.11 のサポート状況は [PaperMC の案内](https://github.com/PaperMC/Paper/issues/14048) を参照してください。

## サーバーへの導入

Java 21 のセキュリティ更新済みのビルドが必要です。たとえば、Microsoft OpenJDK 21 では `CVE-2026-114938` を修正した `21.0.13.1` 以降を使用してください。[Microsoft の告知](https://devblogs.microsoft.com/java/java-openjdk-november-2026-critical-patch-update/)

Java 24 以降では、JOML が非推奨の `sun.misc.Unsafe` を使うメモリ操作を既定で無効にします。起動オプションで `joml.nounsafe` を指定した場合は、その値が優先されます。[JOML の設定](https://github.com/JOML-CI/JOML/wiki/Configuration)

1. [GitHub Releases](https://github.com/BeadiestStar64/Paper/releases) で Minecraft 1.21.11 向けの **Paperclip JAR** をダウンロードします。リリースに記載された SHA-256 と一致することを確認してください。公開前は下記の手順でソースからビルドできます。
2. 既存のサーバーを `stop` で停止し、ワールド、`plugins/`、設定ファイルをバックアップします。
3. 起動スクリプトが参照する Paper の JAR を差し替えます。たとえば `paper.jar` という名前で運用している場合は、ダウンロードした JAR を同じ名前で配置します。
4. 今までの Java オプションでサーバーを起動します。起動コマンドの例は `java -jar paper.jar --nogui` です。起動後は、使用しているプラグインの読み込みと主要機能を確認してください。[Paper の更新手順](https://docs.papermc.io/paper/updating/)

更新やロールバックに使ったファイルを特定できるように、リリースタグと JAR の SHA-256 を控えてください。リリースタグからビルドした JAR は、起動ログと `/version` にタグを表示します。配布版の更新は `/version` のリンクから GitHub Releases で確認できます。

`ver/1.21.11` が更新されると、GitHub Actions がそのコミットのビルドとテストを実行します。検証が通ると、配布番号のパッチを 1 つ上げたリリースに Paperclip JAR と SHA-256 を公開します。[リリースワークフロー](.github/workflows/fork-release.yml)

## バージョンとプラグイン互換性

| 用途 | バージョン |
| --- | --- |
| Minecraft とプラグインの `api-version` | `1.21.11` |
| Paper API の Maven 座標 | `io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT` |
| このフォークの配布番号 | GitHub Releases の SemVer タグ。初回は `v1.0.0`、互換性を維持した修正は `v1.0.1` のように管理します。 |

Paper API を使うプラグインの依存設定と `plugin.yml` の `api-version` は、公式 Paper 1.21.11 と同じです。NMS、リフレクション、バージョン文字列の判定、サーバー同梱ライブラリに依存するプラグインは、実際の構成で動作を確認してください。[Paper API の設定](https://docs.papermc.io/paper/dev/project-setup/)・[Minecraft の内部 API](https://docs.papermc.io/paper/dev/internals/)

サーバー同梱の MySQL Connector/J は 26.10.0 です。このドライバーを使うプラグインについて、Oracle が案内している接続先の対応範囲は MySQL Server 8.4 以降です。[Connector/J の対応バージョン](https://docs.oracle.com/cd/E17952_01/connector-j-en/connector-j-versions.html)

### プラグイン開発者向け

既存のプラグインのビルドには公式の Paper Maven リポジトリを使えます。Gradle での依存指定は次のとおりです。

```kotlin
repositories {
    maven {
        url = uri("https://repo.papermc.io/repository/maven-public/")
    }
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
}
```

Maven では同じ座標を `provided` スコープで指定します。配布するプラグイン JAR には Paper API を同梱しません。[Paper のプロジェクト設定](https://docs.papermc.io/paper/dev/project-setup/)

## ソースからビルド

Git、JDK 21、依存ライブラリの取得に使うインターネット接続が必要です。このリポジトリをクローンし、公開済みの版を再現する場合は該当するリリースタグをチェックアウトしてから実行します。

```sh
./gradlew applyPatches
./gradlew :paper-api:test :paper-server:test :paper-server:createMojmapPaperclipJar
```

Windows の PowerShell では `./gradlew` を `.\gradlew.bat` に置き換えてください。起動用の成果物は `paper-server/build/libs/paper-paperclip-*-mojmap.jar` です。

## ソースコードとライセンス

ビルドに対応するソースコードは、GitHub Release と同じタグで参照できます。ライセンスと帰属表示は [LICENSE.md](LICENSE.md)、パッチの編集手順は [CONTRIBUTING.md](CONTRIBUTING.md) を参照してください。
