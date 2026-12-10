# Limpeza do repositório

Plano para enxugar o Fugueti sem mudar o que o GitHub publica hoje e sem quebrar o flavor Play.
O flavor Nightly fica no código e sai do grafo de build. O resto da limpeza só apaga o que o Gradle deste branch não compila.

Base: branch `main`, Fugueti 16.0.7, em cima do Lawnchair 16 / Launcher3. O repositório tem cerca de 5.500 arquivos rastreados. A maior parte é AOSP e Lawnchair vendorizados. O código do Fugueti cabe em `fugueti/` (1,8 MB).

A release publicada em 7 de dezembro de 2026 foi conferida por download, não por emulador:

| | |
|---|---|
| Tag | `v16.0.7` |
| Arquivo | `FuguetiLauncher-16.0.7.github.release.apk` (18 MB) |
| Pacote | `app.fugueti.launcher` |
| versionCode | `16000700` |
| versionName | `16.0.7` |
| minSdk | 26 |
| targetSdk / compileSdk | 37 |
| SHA-256 | `34b87df5466acb41209ac68a7652dca8af8e56c0fd390afa317fe57b0b0ec131` (bate com `SHA256SUMS.txt`) |

O emulador não entra nesta decisão. O que pode sair do git é o que não entra nesse APK nem no variant Play. Isso se lê no `build.gradle` e no manifesto da release.

## O que já está feito

Os passos 1, 2, 3 e 5 já estão em `main`: o variant Nightly fica pausado, as árvores que nenhum source set compilava saíram do git, a subida do GestureController lê o cache das preferências, e o download segue quando falta Content-Length. Este commit aplica o passo 4. O MOVE do gesto reutiliza o sample e guarda o histórico em primitivos, e o ícone customizado fica em cache.

A única edição de código fora do plano está num commit separado: `HomeScreenGesturesTest` chamava `Launcher.ACTIVITY_TRACKER.getCreatedActivity()`, método que não existe. A chamada passou a `getCreatedContext()`, que é o que o tracker expõe e o que o app já usa. Sem isso a suíte instrumentada não compila. Reverter esse commit devolve a chamada antiga e não mexe neste plano. Reverter o commit deste arquivo tira o plano e não mexe no teste.

Conferência desta base, antes de qualquer limpeza:

- Unit tests `testLawnWithQuickstepGithubDebugUnitTest --tests 'app.fugueti.*'`: 65 testes, 0 falhas.
- Emulador `Fugueti_API_34`, task `connectedLawnWithQuickstepGithubDebugAndroidTest` no pacote `app.fugueti.gestures`. `GestureTestPadTest`: 13 de 13. `HomeScreenGesturesTest`: 12 de 13 na suíte. O que falhou foi `g01_swipeUp` (`gesture SWIPE_UP had no effect`: a gaveta não chegou a `LauncherState.ALL_APPS` em 3 s, nem na tentativa extra). O mesmo teste, rodado sozinho em seguida, passou.

## O que não pode mudar

Estas âncoras são o contrato com quem já instalou e com o Actions. Qualquer limpeza que as renomeie publica um app novo ou um asset que o atualizador não reconhece.

### Release do GitHub

O workflow [`.github/workflows/release.yml`](../.github/workflows/release.yml) roda em tag `v*` e também por `workflow_dispatch`. São duas invocações do Gradle, nesta ordem:

```text
./gradlew assembleLawnWithQuickstepGithubRelease
./gradlew testLawnWithQuickstepGithubDebugUnitTest --tests 'app.fugueti.*'
```

O nome do APK é montado em `build.gradle` como `FuguetiLauncher-<versionName>.<channel>.<buildType>.apk`. O atualizador em `UpdateChecker` procura um asset que termine em `.github.release.apk`. Os três precisam continuar iguais:

- flavor `github` na dimension `channel`
- `applicationId` `app.fugueti.launcher`
- task `assembleLawnWithQuickstepGithubRelease`

`REQUEST_INSTALL_PACKAGES` (o atualizador entrega o APK ao instalador do sistema) e `MANAGE_EXTERNAL_STORAGE` estão em `github/AndroidManifest.xml` e, igual, em `nightly/AndroidManifest.xml`. A release conferida declara os dois. O Play não declara nenhum dos dois. A pausa do Nightly não tira a cópia do manifesto nightly.

`versionCode` continua `major * 1_000_000 + minor * 10_000 + patch * 100`. 16.0.7 é `16000700`. Os dois últimos dígitos ficam livres para o Play.

A assinatura continua em `keystore.properties`, fora do git. Sem esse arquivo o APK local sai com a chave de debug e não atualiza a instalação da release.

### Flavor Play

O Play não é construído pelo Actions deste branch. Mesmo assim o variant já está no Gradle e é o default (`isDefault true` no flavor `play`).

| | GitHub | Play |
|---|---|---|
| applicationId | `app.fugueti.launcher` | `app.fugueti.launcher.play` |
| Task de release | `assembleLawnWithQuickstepGithubRelease` | `assembleLawnWithQuickstepPlayRelease` |
| versionCode | `fuguetiVersionCode` | o mesmo, mais `-Pfugueti.playRebuild=N` |
| Atualizador próprio | sim | não (`isPlayStoreFlavor()` zera o `UpdateChannel`) |
| Permissão de instalar APK | sim | não |
| Fotos / vídeo / uploader de crash | sim | removidos em `play/AndroidManifest.xml` |

O manifesto Play tira, com `tools:node="remove"`: `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` e o `UploaderService`. A checagem depois da limpeza tem de ver a lista inteira. `UpdateChannel.current` também é null no debug (`BuildConfig.DEBUG`). `isPlayStoreFlavor()` continua sendo só `FLAVOR_channel == "play"`.

`isPlayStoreFlavor()` é `BuildConfig.FLAVOR_channel == "play"`. Hoje isso desliga busca em arquivos, o botão de pré-visualização de wallpaper, o uploader de crash e o link de download do Fugueti Feed, e troca o fluxo de doação no About. Esses `if` ficam. Apagar o flavor `play` ou fundir o manifesto dele no `main` devolveria `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` e o `UploaderService` para a ficha da Play.

O `applicationId` do Play não muda. A Play trata outro id como outro app.

## Pausar o flavor Nightly

Neste branch o Nightly já não é publicado. [`.github/workflows/ci.yml`](../.github/workflows/ci.yml) diz que o nightly sai de `17-dev`. Em `main` o flavor, o ícone e o canal de update continuam no código. A pausa tira o variant do grafo. Não apaga o flavor, e não mexe na task da release nem no variant Play.

O que muda:

| Peça | Onde |
|---|---|
| O variant `nightly` deixa de entrar no grafo, salvo com `-Pfugueti.nightly=true` | `androidComponents.beforeVariants` em `build.gradle`, no `selector().withFlavor("channel", "nightly")`, com `enable` ligado só quando a property vale `true` |
| O mesmo filtro no módulo de baseline profile | `baseline-profile/build.gradle`, que declara a mesma dimension `channel`. Sem o filtro dos dois lados, o resolve do variant quebra |
| Uma frase no README, no `CLAUDE.md` e no `CONTRIBUTING.md` | nesta linha (Android 16) o flavor está pausado; o app nightly publicado continua o de `17-dev`. O `CONTRIBUTING.md` ainda diz que cada push em `main` publica o nightly. Isso já não é verdade neste branch |

O que fica:

- Flavor `nightly`, `applicationId` `app.fugueti.launcher.nightly`, `nightlyNumber`, `nightlyVersionName`, `nightlyVersionCode`
- `sourceSets` `nightly` e `lawnWithQuickstepNightly`, a pasta `nightly/`, os SVG `art/icon/nightly_*.svg` e `art/icon/options/**/nightly_*.svg`
- `UpdateChannel.Nightly`, `checkNightly()`, `NIGHTLY_BRANCH`, `autoUpdaterNightly`, o ramo em `FuguetiUpdates` e em `GeneralPreferences.kt`, e o `APPLICATION_ID.contains("nightly")` em `PreferencesDashboard`
- `UpdateChannel.Release`, o alarme das 10:00 e o sufixo `.github.release.apk`. O Play já cai no `null` de `isPlayStoreFlavor()` e não checa
- Os testes que usam `16.0.2-nightly.7` como versão que `AppVersion.parse` recusa (`AppVersionTest`, `SupportLinksTest`)

`NIGHTLY_BRANCH = "main"` neste branch é a trava que impede a linha 16 de oferecer o nightly de `17-dev`. Com o flavor pausado esse caminho não roda. Não trocar a constante para `17-dev` enquanto a pausa durar.

Quem já tem `app.fugueti.launcher.nightly` instalado continua nesse applicationId. A pausa neste branch não atualiza essa instalação e não pede desinstalação. A tag `nightly` no GitHub, publicada a partir de `17-dev`, fica. Não reutilizar o applicationId `.nightly` para outra coisa.

Para voltar, passar `-Pfugueti.nightly=true`. A task continua `assembleLawnWithQuickstepNightlyRelease`. Antes de religar, `checkNightly()` precisa de dois consertos. `assets.firstOrNull()` pega o primeiro asset da tag, e a release também publica `SHA256SUMS.txt`. O filtro do canal release é o sufixo `.github.release.apk`. Esse sufixo não serve aqui: o comentário no código espera `Fugueti.Nightly-CI_<run>-<sha>.apk`. O número do build sai de `VERSION_DISPLAY_NAME` (`16.Dev.(#N)` só quando o CI não é release). Num build local isso é `16.Dev.(<commit>)`, sem `#`, e o número vira 0. `FUGUETI_VERSION` (`16.0.7-nightly.N`) não entra nessa conta.

Ordem segura: pausar o variant e compilar `assembleLawnWithQuickstepGithubRelease` e `assembleLawnWithQuickstepPlayRelease`. Confirmar que `tasks` não lista o variant nightly sem a property, e que com `-Pfugueti.nightly=true` ele volta a configurar. Só depois a frase no README, no `CLAUDE.md` e no `CONTRIBUTING.md`. O `CHANGELOG.md` é histórico. Uma linha nova ("flavor Nightly pausado nesta linha") basta. Não reescrever entradas velhas.

## O que o build nem compila

Isto pode sair do git sem mudar um byte dos dois APKs. Conferido pelos `sourceSets` de `build.gradle`, `wmshell/build.gradle`, `systemUI/shared/build.gradle` e `systemUI/plugin/build.gradle`.

| Árvore | Tamanho | Por que está sobrando |
|---|---|---|
| `wmshell/src` | 9,5 MB, 654 fontes | O módulo só compila `wmshell/shared/src`. |
| `wmshell/res` | 3,7 MB | Os resources do módulo são `shared/` e `shared/res`. |
| `wmshell/multivalentTests` e `multivalentScreenshotTests` | 1,5 MB, com goldens | Nenhum `build.gradle` os inclui. `multivalentTestsForDevice`, `multivalentTestsForDeviceless` e `multivalentScreenshotTestsForDevice` são arquivos vazios, não pastas. |
| `systemUI/shared/biometrics` | 780 KB de tradução | O módulo só compila `systemUI/shared/src` e `res`. |
| `systemUI/shared/keyguard` | 36 KB | Fora do source set. |
| `systemUI/plugin/ExamplePlugin` | 68 KB | O módulo compila `systemUI/plugin/src` (java e aidl) e `res`. O exemplo fica fora. O texto em `Plugin.java` só cita o exemplo. |
| `compose/facade/disabled` | duas classes | O app compila `compose/facade/enabled`. Nada importa o facade disabled. |
| `quickstep/compose` | 76 KB, 4 fontes | Nem `facade/enabled` nem `facade/disabled` entram em source set. `QuickstepComposeFacade` não tem chamador fora dessas duas classes. |
| Pastas citadas e ausentes | nenhuma | `src_flags`, `src_shortcuts_overrides`, `quickstep/recents_ui_overrides` estão no `sourceSets` e não existem no disco. São linhas mortas no Gradle. |

Junto, isso é cerca de 15 MB e mais de 700 fontes que nenhum variant lê. O ganho real é o clone e a busca no editor, não o APK (o R8 já não as via).

`ShellTaskOrganizer`, `RootTaskDisplayAreaOrganizer` e `WindowManagerShellWrapper` só são importados dentro de `wmshell/src` e de `wmshell/multivalentTests`. Esses testes saem junto. `com.android.wm.shell.Flags` mora em `flags/`, não em `wmshell/src`. Antes de apagar, o mesmo `rg` no que compila (`quickstep/src`, `wmshell/shared`, `systemUI/*/src`) para qualquer outro tipo que só exista em `wmshell/src`. Se aparecer um import, aquele arquivo fica.

## O que parece lixo e não é

`prebuilts/libs` tem 219 MB e é 40% do working tree. Não é lixo.

| JAR | Quem compila contra ele |
|---|---|
| `framework-16.jar`, `SystemUI-*-16.jar`, `WindowManager-Shell-16.jar` | o app e todos os módulos (`addFrameworkJar`) |
| `framework-10.jar` … `framework-15.jar` (~186 MB) | `compatLibVQ` … `compatLibVV`, um JAR por versão de Android |

A release declara minSdk 26. Esses módulos de compat entram no APK (`withQuickstepImplementation`). Apagar um JAR quebra o compile. Subir o minSdk para poder apagar os JARs antigos é outra decisão de produto: tira o app de aparelhos que a release de hoje ainda aceita. Fica fora desta limpeza.

O mesmo vale para `src/`, `quickstep/`, `lawnchair/`, `res/`, `systemUI/*/src` e `compatLib/`. É o Launcher3 que a home executa. Encolher isso é um porte, não uma faxina.

`src/main/generated/baselineProfiles/baseline-prof.txt` e o gêmeo em `src/lawnWithQuickstepRelease/generated/` são o perfil que o ART usa na instalação sideload (`LawnchairApp` chama `ProfileInstaller` porque o manifest tira o `InitializationProvider`). Ficam.

## Recomendações de código

Valem para o app inteiro, com prioridade no que roda na main thread ou na subida. Nenhuma delas depende de pausar o Nightly.

### Performance

O `GestureTouchController` é o primeiro `TouchController` e vê cada `MotionEvent` da home, inclusive o scroll de página que ele ignora. Em cada evento, na main thread, o caminho aloca:

- uma `List`, um `TouchPointer` e um `TouchSample` em `MotionEventAdapter.toSample`
- um `Triple` no histórico a cada `MOVE` em `GestureRecognizer.trackFinger`
- um `TwoFingerScores` e uma lista ordenada a cada `MOVE` de dois dedos
- um segundo sample no evento em que o gesto passa a ser interceptado. O `ViewGroup` entrega esse evento aos dois callbacks. Os `MOVE` seguintes vão só para `onControllerTouchEvent`. O sample duplicado é igual ao primeiro (`TouchSample` é data class) e o recognizer descarta, depois da alocação
- um `WindowInsetsCompat` em todo `ACTION_DOWN` para a área de gesto do sistema

Um fling gera dezenas desses objetos no mesmo frame em que o workspace desenha. O recognizer pode reutilizar um sample e um array de ponteiros, e guardar o histórico como primitivos num ring buffer. Os insets mudam pouco: guardar o último valor e atualizar em `OnApplyWindowInsets`.

`CustomIconImages.load` decodifica o PNG de 256 px em toda chamada, sem cache. `IconPackProvider.getDrawable` usa isso no carregamento de ícone. O `IconCache` segura o bitmap final, mas um reload decodifica de novo. Um cache por nome de arquivo, e `recycle()` dos bitmaps intermediários em `save()`, corta o pico.

`GestureController` lê 13 ações, o haptic e a sensibilidade com `firstBlocking()` no construtor. Isso é `runBlocking { first() }` na criação da activity. No cold start o DataStore ainda lê disco. `firstCached()` já é o que o dock e o pull-to-search usam. Os treze collectors ainda chamam `refreshAccessibilityActions()` um por um. Um `combine`, lendo o cache na hora, e um único refresh, tiram esse trabalho da subida.

`trigger()` faz `lifecycleScope.launch` e `flow.first()` com a config já no `StateFlow`. O primeiro gesto espera o `shareIn(Lazily)`. O handler pode ser criado a partir do mapa que já está em memória.

### Estabilidade

`NightlyBuildsRepository.downloadApk` desiste quando `contentLength() <= 0`, antes de ler o corpo. Um redirect sem `Content-Length` marca a atualização como falha. Baixar mesmo assim, e usar o tamanho só para a barra, deixa o canal GitHub resiliente. O filtro `.github.release.apk` que o release já tem continua. O `assets.firstOrNull()` de `checkNightly()` fica no código enquanto o flavor estiver pausado. O conserto, antes de religar, está na seção do Nightly: o sufixo da release não é o nome do asset nightly.

`BackupStore.putPrefsFromXml` e `AndroidBackupRestore.restoredDeviceType` parseiam o XML do backup com `DocumentBuilderFactory` sem desligar DTD. O mesmo factory, do mesmo jeito, está em `NovaSettingsImporter`, `NovaGestureImporter` e `NovaBackupConverter`. Um XML malformado pode travar o restore ou a importação do Nova. `disallow-doctype-decl` deixa o parse só com os elementos esperados. Os dois importers do Nova já têm teste de unidade.

`applyIfAccepted` move bancos, wallpapers e ícones e faz `commit()` dentro de `attachBaseContext`, na main thread. O `rename` no mesmo volume é rápido. O fallback `copyRecursively` de um restore grande segura a subida do processo. Vale medir. Se a cópia for grande, fazê-la antes do restart.

`IconPackProvider.close()` ainda é `TODO("Not yet implemented")`. Nada chama hoje. Se o grafo do Dagger passar a fechar singletons, vira crash na saída. Implementar um `close()` vazio, ou o que o cache de icon packs precisar, tira o `TODO` do caminho.

`FuguetiUpdates.maybeRequestNotificationPermission` usa request code `0`. É o único `requestPermissions` do app. Se outro pedido surgir, os dois resultados se misturam. Um code nomeado evita isso.

### Código limpo

`AboutViewModel.fetchActiveContributors` ainda pede os eventos de `LawnchairLauncher/lawnchair` e pinta o time do Lawnchair como ativo ou idle. A tela About do Fugueti não precisa dessa chamada. É rede na abertura de Ajustes e um nome de upstream no meio do app.

`NightlyBuildsRepository` serve o canal release e, quando o flavor volta, o nightly. O nome continua largo. Renomear não faz parte da pausa.

Cabeçalhos misturam o bloco GPL inteiro e a linha `SPDX`. Um formato só, nos arquivos do Fugueti, deixa o diff legível. Não vale reformatar o AOSP.

Os unit tests de `app.fugueti.*` rodam no CI de pull request e na máquina, sem emulador: `AppVersionTest`, `SupportLinksTest`, `BackupStoreTest`, `DefaultsTest`, `GestureRecognizerTest`, `MotionEventAdapterTest`, `LocaleStringsTest`, `NovaGestureImporterTest`, `NovaSettingsImporterTest`. A task é `testLawnWithQuickstepGithubDebugUnitTest --tests 'app.fugueti.*'`, pelo `~/.cache/fugueti-android17/bin/gw`.

`HomeScreenGesturesTest` e `GestureTestPadTest` são `androidTest`. Não entram nesse workflow e pedem o AVD `Fugueti_API_34`. São a cobertura do toque de verdade. Entram no Actions quando houver um emulador de telefone. O emulador Leanback é de outro projeto.

`rootProject.name` ainda é `lawnchair`. Não muda o APK. Mudar para `fugueti` mexe em caminho de build e em cache do Gradle. Faz sentido junto de uma limpeza de nomes, não sozinho.

## Ordem sugerida

1. Pausar o variant Nightly atrás de `-Pfugueti.nightly=true`, no app e no `baseline-profile`. Não apagar pasta, ícone, `applicationId` nem canal de update. Atualizar o README, o `CLAUDE.md` e o `CONTRIBUTING.md` com a pausa. Compilar os dois variants de release e os unit tests `app.fugueti.*`.
2. Apagar as árvores que nenhum source set compila (`wmshell/src`, `wmshell/res`, testes multivalent, os três arquivos vazios `*ForDevice*`, `biometrics`, `keyguard`, `ExamplePlugin`, `compose/facade/disabled`, `quickstep/compose`) e as três pastas fantasmas no `sourceSets`. Compilar de novo os dois variants. O APK do GitHub tem de continuar `app.fugueti.launcher`, versionCode `16000700` nesta versão, com `REQUEST_INSTALL_PACKAGES`. O variant Play tem de continuar sem `READ_MEDIA_IMAGES`, sem `FOREGROUND_SERVICE` e sem `UploaderService`.
3. Trocar o `firstBlocking()` da subida do `GestureController` pelo cache, e unificar o refresh de acessibilidade.
4. Parar de alocar no `MOVE` do gesto e cachear o ícone customizado.
5. Endurecer o download (content-length) e o parse do XML de backup.

Cada passo é um commit. O passo 1 e o 2 não mudam comportamento do estável nem do Play. Os passos 3 a 5 mudam caminho quente e pedem os unit tests do gesto, do backup e do `AppVersion` antes do merge.

Não entra neste plano: apagar o flavor Nightly, apagar `prebuilts/`, subir o minSdk, reescrever Launcher3, ou mudar `applicationId`.
