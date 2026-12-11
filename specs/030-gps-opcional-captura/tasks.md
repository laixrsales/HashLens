---
description: "Task list for feature 030 - localização opcional na captura"
---

# Tasks: Localização Opcional na Captura

**Input**: Design documents from `/specs/030-gps-opcional-captura/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/, quickstart.md

**Tests**: Incluídos. A Constituição (Princípio IV) exige test-first no cálculo de hashes; as tags
de localização entram no arquivo antes do SHA-256, então `ExifLocation` e `JpegEncoder` são
test-first com vetores fixos (research R12). Os demais testes seguem o padrão do projeto.

**Organization**: Tarefas agrupadas por história de usuário (US1…US3 da spec). Os IDs recomeçam em
T001 nesta feature; em mensagens de commit, cite `030/T0xx`.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: pode rodar em paralelo (arquivos diferentes, sem dependências pendentes)
- **[Story]**: história atendida (US1…US3)

## Path Conventions

- `$PKG/` = `android/app/src/main/java/br/ufv/hashlens/`
- `$TEST/` = `android/app/src/test/java/br/ufv/hashlens/`
- `$ITEST/` = `android/app/src/androidTest/java/br/ufv/hashlens/`
- `$RES/` = `android/app/src/main/res/`
- `$SPEC/` = `specs/030-gps-opcional-captura/`
- `$SPEC002/` = `specs/002-registro-rastreamento-imagens/`

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: permissões e consultas do manifesto. Nenhuma dependência nova (research R2).

- [X] T001 Declarar `ACCESS_FINE_LOCATION` e `ACCESS_COARSE_LOCATION` em `android/app/src/main/AndroidManifest.xml`, com comentário no padrão do arquivo ("Localização opcional na captura, só pedida ao ligar a opção (030 FR-005)"), e acrescentar em `<queries>` um `<intent>` com `ACTION_VIEW` e `<data android:scheme="geo" />` para o "Ver no mapa" (research R8)

**Checkpoint**: `./gradlew :app:assembleDebug` verde.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: formato das tags no arquivo final (entrada do SHA-256), modelos de domínio e a flag do
acervo, usados pelas três histórias.

**⚠️ CRITICAL**: nenhuma história começa antes desta fase.

### Modelos de domínio

- [X] T002 [P] Criar `$PKG/domain/model/CaptureLocation.kt` conforme `$SPEC/data-model.md` §1: `latitude: Double` ("−90..90"), `longitude: Double` ("−180..180"), `accuracyMeters: Float` ("> 0 (obrigatória; sem precisão, não é válida)"), `fixedAt: Instant`, com `require` nos limites
- [X] T003 [P] Criar `$PKG/domain/model/FileLocation.kt` conforme `$SPEC/data-model.md` §2: `latitude`, `longitude` obrigatórios, `accuracyMeters: Float?` ("`null` se a tag não existe"), `fixedAt: Instant?` ("`null` se data ou hora GPS não existem")

### Tags de localização (test-first)

- [X] T004 Teste `$TEST/core/imaging/ExifLocationTest.kt` (Robolectric, `@GraphicsMode(NATIVE)`, `@Config(application = Application::class)`, como `JpegEncoderTest`): escrever num JPEG temporário e reler com `ExifInterface` cada vetor de `$SPEC/contracts/exif-location.md` §6, conferindo as strings exatas de `GPSLatitude`/`Ref`, `GPSLongitude`/`Ref`, `GPSHPositioningError` (arredondada para cima), `GPSDateStamp`, `GPSTimeStamp` (segundos truncados), `GPSVersionID = 2.3.0.0` e `GPSMapDatum = WGS-84`; ausência de `GPSAltitude`, `GPSSpeed`, `GPSImgDirection` e `GPSProcessingMethod`; leitura (`read(bytes): FileLocation?`) devolvendo os valores dos vetores com tolerância de 0,001″, `null` sem as tags de latitude/longitude, e `accuracyMeters`/`fixedAt` nulos quando as tags opcionais faltam (§4). Confirmar uma vez os valores com `exiftool` e anotar no KDoc do teste
- [X] T005 Implementar `$PKG/core/imaging/ExifLocation.kt` (`write(exif: ExifInterface, location: CaptureLocation)` e `read(bytes: ByteArray): FileLocation?`) seguindo `$SPEC/contracts/exif-location.md` §2 e §4, sem usar `ExifInterface.setGpsInfo` (research R4), até T004 passar
- [X] T006 Estender `$TEST/core/imaging/JpegEncoderTest.kt`: `encode(..., location = null)` continua sem nenhuma tag do IFD GPS (regressão do SC-001); `encode(..., location)` grava as tags de T004 junto de `DateTimeOriginal`, `OffsetTimeOriginal`, `Software` e `Orientation`; o pHash dos dois arquivos é igual para o mesmo bitmap e o SHA-256 é diferente
- [X] T007 Acrescentar `location: CaptureLocation? = null` a `JpegEncoder.encode` em `$PKG/core/imaging/JpegEncoder.kt`, chamando `ExifLocation.write` antes do `saveAttributes()`, e atualizar o KDoc (o arquivo só carrega localização quando a pessoa escolhe; aponta para `$SPEC/contracts/exif-location.md`) até T006 passar; `EditRenderer` continua chamando sem `location`

### Flag do acervo

- [X] T008 [P] Acrescentar `hasLocation: Boolean = false` a `$PKG/data/local/LocalImageEntity.kt` com `@ColumnInfo(defaultValue = "0")` e KDoc ("`true` só para capturas gravadas com `CaptureLocation`; edições sempre `false`", `$SPEC/data-model.md` §4); subir `$PKG/data/local/AppDatabase.kt` para `version = 3` com `AutoMigration(from = 2, to = 3)`; gerar `android/app/schemas/br.ufv.hashlens.data.local.AppDatabase/3.json`; estender `$ITEST/data/local/MigrationTest.kt` com 2 → 3 (linhas existentes ficam `hasLocation = false`, sem perda de dados)

**Checkpoint**: `./gradlew :app:testDebugUnitTest` verde; vetores de `exif-location.md` §6 conferidos.

---

## Phase 3: User Story 1 - Registrar uma foto com a localização de onde foi tirada (Priority: P1) 🎯 MVP

**Goal**: a câmera oferece a opção de localização (desligada por padrão), explica e pede a
permissão, mostra o estado da localização, bloqueia o disparador sem localização válida e grava a
localização no arquivo registrado; o acervo indica as fotos com localização.

**Independent Test**: roteiros 1 a 9 e 14 de `$SPEC/quickstart.md` §3: com a opção ligada, o
arquivo da galeria traz só as tags de `exif-location.md` §2 e o registro é confirmado; com a opção
desligada, nenhuma tag GPS.

### Tests for User Story 1

- [X] T009 [P] [US1] Teste `$TEST/ui/capture/LocationStatusTest.kt` (JUnit 5 + Kotest): cada linha de `$SPEC/data-model.md` §6 (`Off`, `NeedsPermission`, `ServiceDisabled`, `Untrusted`, `Searching`, `Ready(accuracyMeters, approximate = !permissãoPrecisa)`); `Ready` vira `Searching` quando a última localização passa de 30 s; disparador habilitado só em `Off` e `Ready`
- [X] T010 [P] [US1] Teste `$TEST/data/location/LocationValidityTest.kt` (Robolectric, `Location` real): aceita localização com 30 s exatos pelo relógio monotônico (`elapsedRealtimeNanos`) e recusa com 30 s + 1 ns; recusa simulada (`LocationCompat.isMock`), sem precisão (`hasAccuracy() == false`) e com precisão ≤ 0; converte a válida em `CaptureLocation` com `fixedAt` a partir de `location.time` (research R3, `$SPEC/contracts/exif-location.md` §3)
- [X] T011 [P] [US1] Estender `$TEST/domain/usecase/CaptureAndRegisterUseCaseTest.kt`: com `location`, o encoder recebe a mesma `CaptureLocation` e a linha do acervo é gravada com `hasLocation = true`; sem `location`, `hasLocation = false`; o restante do fluxo (releitura, `HASH_MISMATCH`, vínculo, envio) não muda; o reenvio (`RetryRegistrationUseCaseTest`) não lê localização nova
- [X] T012 [P] [US1] Estender `$TEST/ui/capture/CaptureViewModelTest.kt` com uma `DeviceLocationSource` falsa: opção começa desligada (FR-002); ligar sem permissão emite o pedido de explicação; permissão negada volta a `Off` (FR-006); "Capturar sem localização" desliga a opção; toque com `Ready` revalida e passa a `CaptureLocation` ao caso de uso; toque com localização que envelheceu desde o último estado não tira a foto e volta a `Searching` (FR-012); `LocationOptIn` mantém o estado entre duas instâncias do ViewModel (FR-003)

### Implementation for User Story 1

- [X] T013 [P] [US1] Criar `$PKG/data/location/LocationOptIn.kt`: `@Singleton` com `StateFlow<Boolean>` inicial `false` e `set(enabled)`, sem persistência (`$SPEC/data-model.md` §5)
- [X] T014 [P] [US1] Criar `$PKG/data/location/LocationValidity.kt` (função pura de validade e conversão para `CaptureLocation`, constante `MAX_AGE = 30 s`) até T010 passar
- [X] T015 [US1] Criar a interface `DeviceLocationSource` e a implementação `AndroidDeviceLocationSource` em `$PKG/data/location/DeviceLocationSource.kt` (`updates(): Flow<Location>` com `LocationManagerCompat.requestLocationUpdates` e `LocationRequestCompat` de intervalo 1 s em qualidade alta; provedor `fused` se `LocationManagerCompat.hasProvider` e API 31+, senão `gps` e `network` combinados; `isEnabled(): Flow<Boolean>` pelo `LocationManagerCompat.isLocationEnabled` e `PROVIDERS_CHANGED_ACTION`; para as atualizações ao cancelar o `Flow`), com binding Hilt em `$PKG/di/LocationModule.kt` (research R2)
- [X] T016 [US1] Criar `$PKG/ui/capture/LocationStatus.kt` (sealed interface do `$SPEC/data-model.md` §6 e a função pura que o calcula a partir de opção, permissão, serviço, última localização e instante atual) até T009 passar
- [X] T017 [US1] Acrescentar `location: CaptureLocation? = null` a `CaptureAndRegisterUseCase.invoke` em `$PKG/domain/usecase/CaptureAndRegisterUseCase.kt`, repassando ao `encoder.encode` e gravando `hasLocation = location != null` na `LocalImageEntity`, até T011 passar
- [X] T018 [US1] Componentes e estados da câmera seguindo a skill `hashlens-ui` e `$SPEC/contracts/ui-states.md` §1, §2 e §5: `LocationStatus` em `CaptureUiState` (`$PKG/ui/capture/CaptureScreen.kt`); alternância "Localização" na barra superior e faixa de status acima do disparador em `$PKG/ui/capture/CameraControls.kt`; disparador bloqueado com descrição "Aguardando localização"; diálogo de explicação e avisos de permissão negada (explicações da localização em `$PKG/ui/common/Permissions.kt`, como as da câmera); ícone "Com localização" na célula em `$PKG/ui/library/LibraryCell.kt` e `LibraryUiState`; textos em `$RES/values/strings.xml`; previews de cada estado do §8 (claro, escuro, fonte ampliada) e screenshots em `$TEST/ui/capture/CaptureScreenshotTest.kt` e `$TEST/ui/library/LibraryScreenshotTest.kt` (Roborazzi); **parar e mostrar os PNGs para aprovação da autora**
- [X] T019 [US1] Após a aprovação de T018, ligar ao `$PKG/ui/capture/CaptureViewModel.kt` e ao `$PKG/ui/capture/CaptureRoute.kt`: injetar `LocationOptIn` e `DeviceLocationSource`; coletar localização só com a opção ligada, permissão concedida e a câmera visível (parar no `ON_STOP`); recalcular `LocationStatus` a cada leitura e a cada 1 s; pedir `ACCESS_FINE_LOCATION` e `ACCESS_COARSE_LOCATION` juntas depois do "Continuar" do diálogo; anunciar "Localização pronta" ao leitor de tela; no toque, revalidar com `LocationValidity` e passar a `CaptureLocation` ao caso de uso; mapear `hasLocation` no `$PKG/ui/library/LibraryMapping.kt`; até T012 passar
- [X] T020 [US1] Métrica `CAPTURE_TO_SAVED("captura_ate_galeria")` em `$PKG/core/metrics/MetricsLogger.kt`, medida no `CaptureViewModel` do toque no disparador até `RegistrationProgress.Saved`, com `outcome` `com_localizacao` ou `sem_localizacao` (SC-004)
- [X] T021 [US1] Teste instrumentado `$ITEST/ui/capture/CaptureLocationScreenTest.kt` (no padrão de `$ITEST/ui/verify/VerifyScreenTest.kt`): a tela sem estado mostra a alternância desligada, a faixa de cada `LocationStatus`, o disparador desabilitado em `Searching` e habilitado em `Ready`, e "Capturar sem localização" dispara a ação certa; descrições de acessibilidade presentes
- [X] T022 [US1] Rodar os roteiros 1 a 9 e 14 de `$SPEC/quickstart.md` §3 no aparelho, no deploy de desenvolvimento, e depois `./gradlew :app:connectedDebugAndroidTest` (apaga acervo, chave e carteira: avisar a autora antes); registrar o resultado no resumo da US

**Checkpoint**: captura com localização registrada e conferida com `exiftool`; captura sem localização inalterada.

---

## Phase 4: User Story 2 - A verificação mostra a localização registrada (Priority: P2)

**Goal**: "Registrada – original" mostra coordenadas, precisão e horário da localização do arquivo,
com a frase de limites e "Ver no mapa" só por toque; nenhum outro resultado mostra localização.

**Independent Test**: roteiros 10 a 12 de `$SPEC/quickstart.md` §3.

### Tests for User Story 2

- [ ] T023 [P] [US2] Estender `$TEST/domain/usecase/VerifyImageUseCaseTest.kt` (research R7): arquivo idêntico a captura válida com tags → `RegisteredOriginal.location` igual ao `FileLocation` lido; sem tags → `location = null`; `RegisteredEdited`, `VisualMatch`, `Tampered` e `NotRegistered` não leem localização, mesmo com tags no arquivo; `verifyRecord(id)` devolve `location = null`
- [ ] T024 [P] [US2] Teste `$TEST/ui/verify/LocationFormatTest.kt` para a formatação de `$SPEC/contracts/exif-location.md` §5: coordenadas com 6 casas e ponto decimal em qualquer `Locale` (testar `pt-BR` e `en-US`); precisão "± N m" arredondada para cima e "± N,N km" acima de 1000 m (separador do idioma); URI `geo:<lat>,<lon>?q=<lat>,<lon>` com ponto decimal

### Implementation for User Story 2

- [ ] T025 [US2] Acrescentar `location: FileLocation? = null` a `VerificationResult.RegisteredOriginal` em `$PKG/domain/model/VerificationResult.kt` e, em `$PKG/domain/usecase/VerifyImageUseCase.kt`, ler `ExifLocation.read(bytes)` (no `defaultDispatcher`) só quando o resultado de `invoke(bytes)` é `RegisteredOriginal`, até T023 passar
- [ ] T026 [P] [US2] Implementar `$PKG/ui/common/LocationFormat.kt` (coordenadas, precisão e URI `geo:`) até T024 passar
- [ ] T027 [US2] Seção "Localização" do resultado seguindo a skill `hashlens-ui` e `$SPEC/contracts/ui-states.md` §3: `LocationFacts` em `$PKG/ui/verify/VerificationFacts.kt` (coordenadas copiáveis, precisão, "Obtida em" no fuso do aparelho com `DateFormat`, frase obrigatória do FR-017, botão "Ver no mapa" só quando houver aplicativo), inserida em `$PKG/ui/verify/VerificationResultScreen.kt` depois dos fatos do original; `VerificationResultAction.OpenMap(uri)` em `$PKG/ui/verify/VerifyUiState.kt`; textos em `$RES/values/strings.xml`; previews (original com localização com e sem "Ver no mapa", original sem localização; claro, escuro, fonte ampliada) e screenshots em `$TEST/ui/verify/`; **parar e mostrar os PNGs para aprovação da autora**
- [ ] T028 [US2] Após a aprovação de T027, ligar `OpenMap` em `$PKG/ui/verify/VerifyViewModel.kt` e `$PKG/ui/verify/VerifyRoute.kt` (efeito que abre `ACTION_VIEW` com a URI `geo:` só no toque; `resolveActivity` decide se o botão aparece) e conferir que "Ver registro" (verificação pelo `recordId`, sem arquivo) não mostra a seção
- [ ] T029 [US2] Estender `$ITEST/ui/verify/VerifyScreenTest.kt`: resultado com localização mostra a seção, a frase de limites e o botão; resultado sem localização não mostra a seção nem campos vazios (US2 cenário 6)
- [ ] T030 [US2] Rodar os roteiros 10 a 12 de `$SPEC/quickstart.md` §3 no aparelho (arquivo com localização alterada por `exiftool -GPSLatitude=…`) e depois `./gradlew :app:connectedDebugAndroidTest` (avisar a autora antes); registrar o resultado no resumo da US

**Checkpoint**: arquivo íntegro mostra a localização com os limites; arquivo com localização alterada não.

---

## Phase 5: User Story 3 - Edições de fotos com localização (Priority: P3)

**Goal**: a edição nunca carrega localização (FR-021) e o editor avisa isso quando a foto do acervo
tem localização (FR-022).

**Independent Test**: roteiro 13 de `$SPEC/quickstart.md` §3.

### Tests for User Story 3

- [ ] T031 [P] [US3] Estender `$ITEST/core/imaging/EditRendererTest.kt`: pai gerado por `JpegEncoder.encode(..., location)` → arquivo editado sem nenhuma tag do IFD GPS (research R10)
- [ ] T032 [P] [US3] Estender `$TEST/ui/editor/EditorViewModelTest.kt`: imagem-pai do acervo com `hasLocation = true` → estado com `showsLocationNotice = true`; `hasLocation = false` ou imagem de terceiro (sem linha no acervo) → `false`

### Implementation for User Story 3

- [ ] T033 [US3] Faixa do FR-022 seguindo a skill `hashlens-ui` e `$SPEC/contracts/ui-states.md` §4: `showsLocationNotice` em `$PKG/ui/editor/EditorUiState.kt`, faixa no topo de `$PKG/ui/editor/EditorScreen.kt` (mesma família visual da faixa "Registrada originalmente por…"), texto em `$RES/values/strings.xml`; previews (com e sem a faixa, e junto da faixa de terceiro se couber) e screenshots em `$TEST/ui/editor/EditorScreenshotTest.kt`; **parar e mostrar os PNGs para aprovação da autora**
- [ ] T034 [US3] Após a aprovação de T033, preencher `showsLocationNotice` em `$PKG/ui/editor/EditorViewModel.kt` a partir do `hasLocation` da linha do acervo da imagem-pai, até T032 passar
- [ ] T035 [US3] Rodar o roteiro 13 de `$SPEC/quickstart.md` §3 no aparelho e depois `./gradlew :app:connectedDebugAndroidTest` (inclui T031; avisar a autora antes); registrar o resultado no resumo da US

**Checkpoint**: versão editada sem localização, aviso no editor, verificação da versão sem localização.

---

## Phase 6: Polish & Cross-Cutting Concerns

**Purpose**: "Como funciona", documentação de referência e medições dos critérios de sucesso.

- [ ] T036 Parágrafo de `$SPEC/contracts/ui-states.md` §6 na "Como funciona" em `$PKG/ui/onboarding/OnboardingScreen.kt` e `$RES/values/strings.xml` (FR-020), com screenshot em `$TEST/ui/onboarding/OnboardingScreenshotTest.kt` e ajuste de `$ITEST/ui/onboarding/OnboardingScreenTest.kt` se o conteúdo mudar de página; **parar e mostrar o PNG para aprovação da autora**
- [ ] T037 [P] Atualizar `docs/referencia/ux.md` §4.1, §4.4, §4.6, §4.8, §4.10 e glossário §6 com o delta de `$SPEC/contracts/ui-states.md` (research R11)
- [ ] T038 [P] Nota na `$SPEC002/contracts/hashing-spec.md` §5: "sem tags GPS, exceto quando a pessoa liga a opção de localização; formato em `specs/030-gps-opcional-captura/contracts/exif-location.md`" (research R11)
- [ ] T039 Medir SC-001 a SC-006 no aparelho conforme `$SPEC/quickstart.md` §4 e registrar em `docs/resultados/sc-030-localizacao.md` (tabelas de capturas, distâncias Haversine do SC-003 e medianas da métrica `captura_ate_galeria` do SC-004); se o tempo até a primeira localização inviabilizar o uso (⚠️ R2), registrar e propor à autora o plano B (`play-services-location`)
- [ ] T040 Conduzir o teste do SC-007 (≥ 5 pessoas, roteiro 10 do quickstart) e registrar em `docs/resultados/sc-030-localizacao.md`
- [ ] T041 Rodar `./gradlew :app:testDebugUnitTest :app:detekt` e `./gradlew :app:connectedDebugAndroidTest` (avisar a autora antes) e corrigir o que surgir; acrescentar ao `README.md` uma linha sobre a opção de localização se a seção de funcionalidades listar as telas

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (1)**: sem dependências.
- **Foundational (2)**: depende de 1; bloqueia as histórias. T005 depende de T002–T004; T007 de T005 e T006.
- **US1 (3)**: depende de 2. T014 depende de T010; T016 de T009; T017 de T007, T008 e T011; T019 depende da aprovação de T018 e de T013–T017; T020 de T019; T021 de T018; T022 de T019–T021.
- **US2 (4)**: depende de 2 (T003, T005). Pode começar em paralelo à US1, mas o roteiro T030 precisa de um arquivo registrado com localização (US1 concluída). T025 depende de T023; T026 de T024; T028 da aprovação de T027.
- **US3 (5)**: depende de 2 (T007, T008). T031 pode rodar logo após a fundação; o roteiro T035 precisa da US1. T034 depende da aprovação de T033 e de T032.
- **Polish (6)**: depois das três histórias. T039 e T040 dependem de T022, T030 e T035.

### Within Each User Story

- Testes escritos e falhando antes da implementação.
- Tela sem estado com previews e screenshots aprovada pela autora antes da ligação ao ViewModel.
- Testes no aparelho (roteiro do quickstart e depois os instrumentados, que apagam os dados do app)
  antes de dar a história por concluída.

### Parallel Opportunities

- Fundação: T002, T003 e T008; T004 e T006 podem ser escritos juntos (o T006 só passa depois de T005).
- US1: T009–T012 (testes); T013 e T014.
- US2: T023 e T024; T026 enquanto T025 avança.
- US3: T031 e T032.
- Polish: T037 e T038.

---

## Parallel Example: Phase 2

```bash
Task: "Criar CaptureLocation em $PKG/domain/model/CaptureLocation.kt"
Task: "Criar FileLocation em $PKG/domain/model/FileLocation.kt"
Task: "hasLocation + AutoMigration 2→3 em $PKG/data/local/"
```

## Parallel Example: User Story 1

```bash
Task: "Teste LocationStatusTest em $TEST/ui/capture/LocationStatusTest.kt"
Task: "Teste LocationValidityTest em $TEST/data/location/LocationValidityTest.kt"
Task: "Estender CaptureAndRegisterUseCaseTest em $TEST/domain/usecase/"
Task: "Estender CaptureViewModelTest em $TEST/ui/capture/CaptureViewModelTest.kt"
```

## Parallel Example: User Story 2

```bash
Task: "Estender VerifyImageUseCaseTest em $TEST/domain/usecase/VerifyImageUseCaseTest.kt"
Task: "Teste LocationFormatTest em $TEST/ui/verify/LocationFormatTest.kt"
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Fases 1 e 2.
2. Fase 3 (US1): o arquivo registrado já carrega a localização, verificável por qualquer leitor de
   metadados.
3. **STOP and VALIDATE** com os roteiros 1 a 9 e 14 no aparelho.

### Incremental Delivery

1. Setup + Foundational → tags de localização testadas no arquivo final.
2. US1 → captura com localização registrada (MVP).
3. US2 → localização na verificação, com os limites.
4. US3 → edição sem localização e aviso.
5. Polish → "Como funciona", documentação e medições para o TCC.

---

## Notes

- Branches: seguir a memória de branches da autora (fundação numa branch, uma branch por história,
  Polish inteira numa só). A `feature/030-gps-opcional-captura` hoje tem só a documentação;
  **perguntar à autora antes de abrir cada branch nova** no `/speckit-implement`.
- O agente NÃO faz commits: ao fim de cada tarefa ou fase, para, resume as mudanças e sugere uma
  mensagem de commit; a autora revisa e commita.
- Marcar cada task como `[X]` logo ao concluí-la, editando `tasks.md` sem passar pelo Prettier.
