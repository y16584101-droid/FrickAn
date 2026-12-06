# 🏝️ Pickle Island

Galaxy（Android 14/15）向けの、アニメーション重視の Dynamic Island アプリです。
Kotlin + Jetpack Compose 製で、画面の上に常駐するピル型アイランドが、物理スプリングで弾みながら
折りたたみ → コンパクト → 展開 → アラート の4状態をなめらかに行き来します。

- アプリ名: **Pickle Island**
- パッケージ名: `com.pickle.dynamicisland`
- minSdk 26 / targetSdk 34 / compileSdk 34

## できること

| 機能 | 内容 |
| --- | --- |
| 常駐オーバーレイ | `TYPE_APPLICATION_OVERLAY` の上に `ComposeView` を載せ、専用 `LifecycleOwner` で120Hzのアニメーションを維持 |
| 4状態 | `Collapsed`（パンチホール風の極小ピル＋呼吸アニメ）/ `Compact`（波形＋曲名＋バッテリー）/ `Expanded`（Xiaomi Hyper Island 風）/ `Alert`（カードが降りてくるポップ） |
| 1つだけの展開 | アクティビティが1つ（音楽だけ・タイマーだけ・通知・充電・待機中など）のときは、**小ピルを上に残さない**。ピル自身が下へ移動しながら幅・高さ・角丸をカードへモーフして飛び出し、カメラ穴の周りには何も残らない。閉じるとカードが縮みながらピルの位置へ戻る |
| Xiaomi Hyper Island 風レイアウト | 2つ以上あるときは小さなピル（副項目）が上に残り、その下に画面幅−24dp・角丸28dpのカードが上端からスプリングで降下。カード下端中央にドラッグハンドル。中身は一拍遅れてフェード＋スケールで入る |
| 丸いサブピル（2つ目） | もう1つアクティビティが現れると、先にあった項目が右へ寄って**丸いピル**になり、新しい項目がメインピルに入る。丸ピルをタップすると主役を入れ替え（展開対象の切り替え） |
| 時計アプリ対応 | Samsung時計・Google時計などの進行中タイマー通知（残り時間・タイトル・一時停止/停止アクション）を拾って、タイマーとしてライブ表示。停止ボタンは時計アプリの通知アクションをそのまま発火 |
| 地図アプリ対応 | Googleマップ・Yahoo!カーナビ等のナビ進行中通知（次の案内・距離・到着時刻・アイコン）を拾って、ナビカードとして表示 |
| 「閉じたら出る」 | 時計・地図の通知は、そのアプリ自身が前面にあるあいだは出さず、別アプリやホームへ移った瞬間にピルへ出現（ユーザー補助の `TYPE_WINDOW_STATE_CHANGED` で前面パッケージを追跡） |
| 画面回転 | `AccessibilityService` の `Configuration` は回転で更新されないため、`DisplayManager.DisplayListener`＋`IslandRootView.onConfigurationChanged` で検知し、`WindowMetrics`（API30+）/`getRealSize` で実画面サイズを直接取得。`isLandscape = 幅 > 高さ` を `IslandDisplay` 経由で UI に渡し、ウィンドウを再計測・再センタリング。横向きではピルの文字を消してアイコンだけを残し、タップで横長カードに展開 |
| スプリングモーフ | `Animatable` + `spring(dampingRatio = 0.62, stiffness = 340)` で幅・高さ・角丸がわずかにオーバーシュート。内包コンテンツもスケール＆透明度で連動して切り替わる |
| ゴム引っ張り | 指で上下左右に引っ張るとゴムのように追従（`rubberDelta`）。離すと `spring(0.48, 420)` で「ぷるん」と戻る。下へ引くと展開、上へ弾くと収納 |
| メタボール風サブピル | コンパクト／アラート時に、黒ピルの横へ小さな丸サブピルがネック（ブリッジ）を伸ばして分離・合体。再生マークや充電稲妻を表示し、タップで再生/停止 |
| 120Hz波形 | `withInfiniteAnimationFrameMillis` で毎フレーム時刻を取得し、イコライザー・ネオングロー・呼吸を描画フェーズだけで更新（再コンポーズなし） |
| 通知連携 | `NotificationListenerService` が実通知を拾ってアイランドに表示 |
| 充電連携 | `ACTION_BATTERY_CHANGED` を常時受信し、充電開始・終了でアラート |
| メディア | `MediaSessionManager` 経由で再生中トラックを取得、再生/一時停止/次へ/前へを操作（通知アクセスが必要） |
| タイマー | アプリ内タイマー（90秒デモ）。リング表示と終了アラート |
| テスト画面 | 権限がなくてもアプリ内プレビューで全アニメーションを試せる。権限へのワンタップ導線つき |

## ビルド（GitHub Actions）

`.github/workflows/build-apk.yml` が `main` / `master` への push と手動実行（workflow_dispatch）で走ります。

1. GitHub で空のリポジトリを作成
2. このフォルダの中身をリポジトリ直下に push（`git init` → `git add .` → `git commit` → `git remote add origin ...` → `git push -u origin main`）
3. Actions タブ → **Build APK** が自動実行
4. 完了後、ビルド結果ページ下部の **Artifacts → PickleIsland-debug-apk** から `PickleIsland-debug.apk` をダウンロード
5. `main` / `master` への push 時は Releases にも APK が添付されます（`v<ビルド番号>` タグ）

ワークフローは `gradle/actions/setup-gradle@v4` で Gradle 8.9 を入れ、`gradle assembleDebug` を直接実行するため、
`gradle-wrapper.jar` が無い環境でもビルドできます（このリポジトリには wrapper も同梱済み）。

### ローカルでビルドする場合

JDK 17 と Android SDK（platform 34 / build-tools 34）が必要です。

```bash
./gradlew assembleDebug
# 出力: app/build/outputs/apk/debug/app-debug.apk
```

> この環境（JDK 17 + Gradle 8.9 + Android SDK 34）で `assembleDebug` が通ることを確認済みです（APK 8.5MB）。

## スマホへのインストールと初期設定

1. APK を Galaxy に転送してインストール（提供元不明アプリのインストールを許可）
2. アプリを開き、**オーバーレイ表示 →「許可する」** で「他のアプリの上に重ねて表示」を ON
3. **通知へのアクセス →「許可する」** で Pickle Island を ON（実通知・メディア連携に使用）
4. **「アイランドを起動」** を押すと、画面上部に常駐します
5. 通知の許可を求められたら許可（常駐通知が消えます。拒否しても動作します）

### 操作

- 折りたたみピルをタップ → 展開（1つだけならピル自身が飛び出し、2つ以上ならピルを残してカードが下りてくる）
- 右の丸いピルをタップ → 主役を入れ替え（もう一方のアクティビティをメインに）
- もう一度ピルをタップ / カードの外（透明部分）をタップ → 収納
- ピルを下に引っ張る（約54dp以上）→ 展開
- ピルを上に弾く（約42dp以上）→ 収納
- カード内の再生／前へ／次へ／シーク／停止／通知タップはそのまま操作できます
- 設定画面のスライダーで位置・サイズ・バウンスを即時調整（オーバーレイにも反映）
- 横向き：同一の上端中央位置のまま。文字は出ず、状態アイコンだけ表示。タップで横長カード

## 構成

```
.
├── .github/workflows/build-apk.yml     # APK 自動ビルド
├── settings.gradle.kts
├── build.gradle.kts                    # AGP 8.5.2 / Kotlin 1.9.24
├── gradle.properties
├── gradlew / gradlew.bat / gradle/wrapper/
└── app/
    ├── build.gradle.kts                # Compose BOM 2024.06.00 / compose compiler 1.5.14
    └── src/main/
        ├── AndroidManifest.xml         # オーバーレイ / FGS(specialUse) / 通知リスナー
        ├── java/com/pickle/dynamicisland/
        │   ├── MainActivity.kt         # 権限導線・起動/停止
        │   ├── island/
        │   │   ├── DynamicIsland.kt    # 4状態の Compose UI・スプリング・ドラッグ・サブピル・波形
        │   │   ├── IslandController.kt # 状態の単一ソース（StateFlow）
        │   │   ├── IslandModel.kt      # 状態モデル
        │   │   ├── IslandSettings.kt   # ライブ調整値の永続化
        │   │   ├── IslandOverlayService.kt      # ComposeView オーバーレイ + 充電監視
        │   │   ├── IslandLifecycleOwner.kt      # サービス用 Lifecycle/SavedState owner
        │   │   ├── ViewTreeOwnerBinder.java     # ComposeView へ owner を渡す Java ブリッジ
        │   │   ├── IslandNotificationListener.kt# 実通知のキャッチ
        │   │   └── MediaBridge.kt      # MediaSession 連携
        │   └── ui/
        │       ├── ControlScreen.kt    # 設定＆テスト画面
        │       └── Theme.kt            # ダークテーマ
        └── res/                        # アイコン・テーマ・色
```

## 調整のヒント

- **もっと弾ませたい**: 設定の「バウンス（柔らかさ）」を 0.4 前後へ、「硬さ」を 500 以上へ
- **ゆったり動かしたい**: 硬さを 150〜200 に下げる
- **パンチホールにぴったり合わせたい**: Y位置を 0〜8dp、ピルの高さを 30dp 前後に
- **展開カードを大きく**: 展開時の幅 380dp / 高さ 252dp まで（画面幅に合わせて自動でクランプされます）

## 注意点

- 常駐には前景サービス（`specialUse`）を使うため、通知領域に「Pickle Island 稼働中」が出ます。通知の「停止」で終了できます。
- Samsung 端末はバッテリー最適化でサービスが落ちることがあります。設定 → アプリ → Pickle Island → バッテリー → **「制限なし」** にすると安定します。
- 通知アクセスを許可するまで、メディアのトラック情報と実通知の表示は動きません（テストボタンとプレビューは権限なしで動きます）。
- ロック画面の上には表示されません（`TYPE_APPLICATION_OVERLAY` の仕様）。
- オーバーレイのウィンドウはピルの周囲に約12dpの余白を持ち、その範囲はタップを受け止めます（ドラッグで伸びるための余白です）。展開中はカード外の透明部分も「タップで閉じる」になります。
