# Implementation Plan: Localização Opcional na Captura

**Branch**: `feature/030-gps-opcional-captura` | **Date**: 2026-12-10 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/030-gps-opcional-captura/spec.md`

## Summary

A pessoa pode ligar, na câmera, a opção de incluir a localização na foto (desligada por padrão e
a cada abertura do app). Com a opção ligada, o app acompanha a localização do aparelho pelo
`LocationManager` (via `androidx.core`, sem Google Play Services) e só libera o disparador com uma
localização de até 30 s, não simulada e com precisão. O `JpegEncoder` grava latitude, longitude,
precisão e horário da localização no EXIF antes do SHA-256, então a localização fica coberta pelo
registro sem nenhuma mudança no contrato, no payload assinado ou no atestador. A verificação mostra
a localização só quando o arquivo é idêntico a uma captura registrada, com a frase de limites do
princípio V. Edições nunca carregam localização; o editor avisa isso. O acervo ganha a flag
`hasLocation` (Room 2 → 3). Decisões em [research.md](./research.md).

## Technical Context

**Language/Version**: Kotlin 2.4 (JDK 17), como o app.

**Primary Dependencies**: as atuais. Usa `androidx.core` (`LocationManagerCompat`,
`LocationRequestCompat`, `LocationCompat.isMock`) e `androidx.exifinterface` 1.4.2, já no app.
Nenhuma dependência nova (R2; `play-services-location` fica como plano B).

**UI/UX**: sem nova direção visual; reutiliza tema, ícones Material e componentes existentes
(`StatusBadge`, `Section`, `Fact`, `ErrorState`, padrão de permissão da câmera). Estados novos em
[contracts/ui-states.md](./contracts/ui-states.md), na ordem do CLAUDE.md: componentes → telas sem
estado com previews de todos os estados + Roborazzi → revisão da autora → ligação ao ViewModel.

**Storage**: arquivo JPEG (tags GPS no EXIF, [contracts/exif-location.md](./contracts/exif-location.md));
Room com uma coluna nova (`LocalImageEntity.hasLocation`, `AutoMigration` 2 → 3); opção em memória
(`LocationOptIn`). Nada on-chain.

**Testing**: Robolectric + Kotest para `ExifLocation` e `JpegEncoder` com vetores fixos
(test-first, R12); JUnit 5 + MockK para `LocationStatus`, `CaptureAndRegisterUseCase` e
`VerifyImageUseCase`; Roborazzi para os estados de ui-states §8; roteiro no aparelho
([quickstart.md](./quickstart.md) §3).

**Target Platform**: Android 8.0+ (minSdk 26, targetSdk 37), aparelho com GPS.

**Project Type**: mobile-app (só o módulo `:app`; `contracts/`, `:attestation` e `:attester` sem
mudança).

**Performance Goals**: com localização já disponível, no máximo 1 s a mais do toque até a foto
salva (SC-004); localização acompanhada só enquanto a câmera está visível com a opção ligada.

**Constraints**: localização nunca enviada a serviço nenhum (FR-014); coordenadas fora do banco
local (R9); nenhum app de mapas aberto sem toque (FR-019); payload, contrato e ABI intocados
(FR-013).

**Scale/Scope**: 1 classe nova de núcleo (`ExifLocation`), 1 fonte de localização
(`DeviceLocationSource`), 1 estado em memória (`LocationOptIn`), 2 casos de uso alterados
(`CaptureAndRegister`, `VerifyImage`), 1 migração Room, 5 telas com estados novos (câmera,
resultado da verificação, editor, acervo, Como funciona), 1 métrica nova (`captura_ate_galeria`).

Nenhum item em aberto: as 2 clarificações da sessão de 2026-12-10 estão incorporadas (R3, R10).

## Constitution Check

_GATE: Must pass before Phase 0 research. Re-check after Phase 1 design._

| Princípio                       | Verificação                                                                                                                                                                                 | Status |
| ------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------ |
| I. Integridade da cadeia        | Tags gravadas antes do SHA-256; releitura e conferência da galeria inalteradas; edições continuam exigindo pai confirmado                                                                   | ✅     |
| II. Determinismo                | pHash calculado sobre pixels, não muda; SHA-256 continua sobre o arquivo final; formato das tags documentado com vetores (exif-location §6); nada exige novo deploy                         | ✅     |
| III. Chaves no custodiante      | Sem mudança                                                                                                                                                                                 | ✅     |
| IV. Test-first                  | `ExifLocation` e `JpegEncoder` (entrada do SHA-256) com testes antes da implementação e vetores fixos; classificador da verificação testado com e sem localização                           | ✅     |
| V. Verificação aberta e honesta | Localização mostrada só para arquivo idêntico ao registro; frase obrigatória "não comprova sozinho que o aparelho estava nesse lugar"; simulada recusada; limite residual declarado         | ✅     |
| VI. Privacidade                 | Desligada por padrão e a cada abertura (texto do princípio: "não são gravados por padrão"); nada publicado on-chain; sem altitude nem provedor; coordenadas fora do banco; mapa só ao toque | ✅     |
| VII. Simplicidade               | Sem serviço, sem dependência nova, sem mudança de contrato; uma coluna no Room                                                                                                              | ✅     |
| VIII. Experiência compreensível | Explicação antes da permissão; estados da localização com ícone e texto; previews de todos os estados antes da ligação; acessibilidade nos controles novos                                  | ✅     |
| IX. Origem exclusiva            | Sem mudança: registro continua exigindo vínculo atestado e assinatura P-256                                                                                                                 | ✅     |

**Re-check pós-design (Phase 1)**: ✅ sem violações. Ponto de interpretação registrado: o
princípio VI diz que GPS "não é gravado por padrão" e não proíbe a gravação por escolha da pessoa;
a constituição não precisa de emenda. A hashing-spec da 002 §5 ("sem tags GPS") passa a apontar para
exif-location.md (R11).

## Project Structure

### Documentation (this feature)

```text
specs/030-gps-opcional-captura/
├── spec.md
├── plan.md                  # Este arquivo
├── research.md              # Phase 0
├── data-model.md            # Phase 1
├── quickstart.md            # Phase 1
├── contracts/               # Phase 1
│   ├── exif-location.md     # Tags GPS gravadas, validade, leitura e vetores
│   └── ui-states.md         # Delta do ux.md: estados, textos e previews
├── checklists/
│   └── requirements.md
└── tasks.md                 # Phase 2 (/speckit-tasks)
```

### Source Code (repository root)

```text
android/app/src/
├── main/
│   ├── AndroidManifest.xml                         # + ACCESS_FINE/COARSE_LOCATION; <queries> geo
│   ├── java/br/ufv/hashlens/
│   │   ├── core/imaging/ExifLocation.kt            # novo: escrita/leitura das tags (exif-location §2, §4)
│   │   ├── core/imaging/JpegEncoder.kt             # + parâmetro location: CaptureLocation?
│   │   ├── core/metrics/MetricsLogger.kt           # + CAPTURE_TO_SAVED ("captura_ate_galeria")
│   │   ├── data/location/DeviceLocationSource.kt   # novo: LocationManagerCompat → Flow<Location>
│   │   ├── data/location/LocationOptIn.kt          # novo: @Singleton, StateFlow<Boolean> = false
│   │   ├── data/local/LocalImageEntity.kt          # + hasLocation
│   │   ├── data/local/AppDatabase.kt               # version 3, AutoMigration(2, 3)
│   │   ├── domain/model/CaptureLocation.kt         # novo
│   │   ├── domain/model/FileLocation.kt            # novo
│   │   ├── domain/model/VerificationResult.kt      # RegisteredOriginal.location
│   │   ├── domain/usecase/CaptureAndRegisterUseCase.kt  # location → encoder; hasLocation
│   │   ├── domain/usecase/VerifyImageUseCase.kt    # lê FileLocation só em RegisteredOriginal
│   │   ├── ui/capture/LocationStatus.kt            # novo: máquina de estados pura (data-model §6)
│   │   ├── ui/capture/                             # alternância, faixa, diálogo, disparador bloqueado
│   │   ├── ui/common/Permissions.kt                # + explicações da localização
│   │   ├── ui/verify/VerificationFacts.kt          # + seção Localização, "Ver no mapa"
│   │   ├── ui/editor/                              # + faixa do FR-022
│   │   ├── ui/library/LibraryCell.kt               # + ícone "Com localização"
│   │   └── ui/onboarding/OnboardingScreen.kt       # + parágrafo da "Como funciona"
│   └── res/values/strings.xml                      # textos de ui-states
├── test/java/br/ufv/hashlens/
│   ├── core/imaging/ExifLocationTest.kt            # vetores de exif-location §6 (Robolectric)
│   ├── core/imaging/JpegEncoderTest.kt             # + com/sem localização
│   ├── ui/capture/LocationStatusTest.kt
│   └── domain/usecase/                             # CaptureAndRegister, VerifyImage
└── androidTest/java/br/ufv/hashlens/
    └── core/imaging/EditRendererTest.kt            # + pai com localização → edição sem GPS

android/app/schemas/.../3.json                       # schema Room exportado
specs/002-registro-rastreamento-imagens/contracts/hashing-spec.md  # §5: nota para exif-location.md
docs/referencia/ux.md                               # §4.1, §4.4, §4.6, §4.8, §4.10, §6
docs/resultados/sc-030-localizacao.md               # medições do quickstart §4
```

**Structure Decision**: só o módulo `:app` muda. A escrita e a leitura das tags ficam em
`core/imaging/` ao lado do `JpegEncoder`, porque fazem parte do arquivo final que entra no
SHA-256. A fonte de localização fica em `data/location/` (novo pacote), atrás de uma interface para
os testes do ViewModel usarem uma fonte falsa.

## Key Flows (referência para implementação)

**Captura com localização (US1)**: câmera visível e `LocationOptIn = true` com permissão →
`DeviceLocationSource.updates()` (provedor `fused` na API 31+, senão `gps` + `network`) →
`LocationStatus` a cada leitura e a cada segundo (para envelhecer o `Ready`) → toque no disparador
com `Ready` → revalida (≤ 30 s, não simulada, com precisão) → `CaptureLocation` →
`CaptureAndRegisterUseCase(photo, rotation, wallet, location)` → `JpegEncoder.encode(..., location)`
grava as tags com o restante do EXIF → SHA-256, pHash, galeria, releitura, vínculo, assinatura e
transação iguais à 020 → `LocalImageEntity(hasLocation = true)`.

**Captura bloqueada (US1 cenário 7)**: status `Searching`, `ServiceDisabled` ou `Untrusted` →
disparador desabilitado com a faixa e "Capturar sem localização" → a ação põe
`LocationOptIn = false` → status `Off` → disparador habilitado.

**Verificação (US2)**: `VerifyImageUseCase(bytes)` → classificação da 020 → se
`RegisteredOriginal`, `ExifLocation.read(bytes)` → `RegisteredOriginal(record, location)` → seção
Localização com frase de limites e "Ver no mapa" (`geo:`), só por toque.

**Edição (US3)**: `EditRenderer` inalterado (recodifica pixels sem localização); `EditorViewModel`
consulta `hasLocation` do pai no acervo para mostrar a faixa.

## Complexity Tracking

Nenhuma violação a justificar.
