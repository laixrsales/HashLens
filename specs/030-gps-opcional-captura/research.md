# Research: Localização Opcional na Captura

**Feature**: [spec.md](./spec.md) | **Plan**: [plan.md](./plan.md) | **Date**: 2026-12-10

Itens marcados com ⚠️ dependem de conferência no aparelho durante a implementação.

## R1. Onde a localização entra no registro (contrato inalterado)

- **Decision**: a localização é gravada no EXIF do JPEG final pelo `JpegEncoder`, antes do
  SHA-256 (mesmo ponto de `DateTimeOriginal`). Nada muda no contrato, no payload de assinatura v1,
  no atestador nem no ABI.
- **Rationale**: o SHA-256 já é calculado sobre o arquivo final com os metadados (princípio I,
  hashing-spec §5), e o payload assinado cobre o SHA-256. Alterar um byte da localização muda o
  SHA-256, e o arquivo deixa de ser idêntico ao registro. O pHash é calculado sobre os pixels
  decodificados e não muda (princípio II). Evita novo deploy e a refação da matriz de avaliação
  da 020.
- **Alternatives considered**:
  - Publicar as coordenadas on-chain: viola o princípio VI (dado permanente e público).
  - Publicar um hash da localização num campo novo do registro: exige contrato v3, novo deploy e
    nova avaliação, sem ganho de prova (o SHA-256 do arquivo já cobre a localização). Só faria
    sentido se a verificação de uma edição precisasse saber que a original tinha localização, o
    que a clarificação Q2 descartou.

## R2. API de localização

- **Decision**: `LocationManager` do sistema via `androidx.core` (`LocationManagerCompat`,
  `LocationRequestCompat`), com atualizações contínuas enquanto a tela de captura está visível e a
  opção está ligada. Provedor: `fused` quando o aparelho o expõe (API 31+), senão `gps` com
  `network` como complemento. ⚠️ conferir o tempo até a primeira localização no aparelho de testes.
- **Rationale**: não adiciona dependência (o `androidx.core` já está no app) nem exige Google Play
  Services, coerente com o princípio VII. A precisão de um provedor de satélite é suficiente para
  o SC-003, e a precisão reportada vai junto no arquivo.
- **Alternatives considered**:
  - `FusedLocationProviderClient` (`play-services-location`): primeira localização mais rápida e
    menor consumo, mas traz o Google Play Services como dependência nova só para isto. Fica como
    plano B se o R2 ⚠️ mostrar tempo inaceitável no aparelho.
  - Pedir uma única localização no toque do disparador (`getCurrentLocation`): atrasaria cada foto
    em segundos e conflita com o SC-004 (≤ 1 s a mais).

## R3. Localização válida no momento da captura

- **Decision**: no toque do disparador, o app pega a última localização recebida e a aceita só se
  `SystemClock.elapsedRealtimeNanos() − location.elapsedRealtimeNanos ≤ 30 s` e
  `LocationCompat.isMock(location) == false`. Sem localização válida, o disparador está
  desabilitado (clarificação Q1); a validação é repetida no toque para cobrir a localização que
  envelheceu entre o último quadro e o toque.
- **Rationale**: `elapsedRealtimeNanos` é monotônico (não sofre com troca de hora do aparelho).
  `LocationCompat.isMock` cobre `isFromMockProvider` (API < 31) e `isMock` (API 31+).
- **Alternatives considered**: usar `location.time` (relógio de parede, sujeito a ajustes de hora);
  aceitar localização mais antiga com aviso (contraria a Q1).

## R4. Formato das tags EXIF

- **Decision**: gravar só `GPSVersionID`, `GPSLatitudeRef`/`GPSLatitude`,
  `GPSLongitudeRef`/`GPSLongitude`, `GPSHPositioningError`, `GPSDateStamp`/`GPSTimeStamp` (UTC do
  horário da localização) e `GPSMapDatum = WGS-84`, com os valores escritos explicitamente
  (formato em [contracts/exif-location.md](./contracts/exif-location.md)). Não usar
  `ExifInterface.setGpsInfo(Location)`.
- **Rationale**: `setGpsInfo` também grava altitude, velocidade e o nome do provedor
  (`GPSProcessingMethod`), fora do escopo e com mais informação do que o necessário (princípio VI).
  Escrever os valores explicitamente torna o formato testável com vetores fixos (princípio IV).
  `GPSHPositioningError` (EXIF 2.31) é a tag padrão para precisão horizontal em metros e é lida
  por leitores comuns (exiftool).
- **Alternatives considered**: guardar a precisão em `UserComment` ou `ImageDescription` (fora do
  padrão; leitores não reconhecem).

## R5. Escolha e permissão

- **Decision**:
  - O estado da opção fica num `@Singleton` em memória (`LocationOptIn`), inicializado como
    desligado. Sobrevive à navegação entre telas e zera quando o processo é encerrado (FR-003).
  - Ao ligar a opção sem permissão concedida, o app mostra a explicação do FR-004 e, ao confirmar,
    pede `ACCESS_FINE_LOCATION` e `ACCESS_COARSE_LOCATION` juntas (exigência do Android 12+ para
    a pessoa poder escolher "aproximada"). A explicação aparece sempre que a permissão ainda não foi
    concedida; com a permissão concedida, ligar a opção é imediato.
  - Permissão negada: a opção volta a desligada e aparece o aviso do US1 cenário 5, reaproveitando
    `PermissionStatus` (negada → pedir de novo; negada de vez → abrir as configurações).
  - Só aproximada concedida: a opção funciona, e o estado mostra "aproximada" (edge case da spec).
- **Rationale**: nenhum dado persistido para a opção (privacidade por padrão); reaproveita o padrão
  de permissão da câmera.
- **Alternatives considered**: DataStore com reset na abertura (persistência sem uso); explicar só
  na primeira vez da instalação (precisaria persistir uma flag, e a pessoa que negou e voltou
  merece a explicação de novo).

## R6. Estados da localização na câmera

- **Decision**: máquina de estados pura em Kotlin (`LocationStatus`), calculada a partir de opção,
  permissão, serviço de localização ligado e última localização: `Off`, `NeedsPermission`,
  `ServiceDisabled`, `Searching`, `Ready(accuracyMeters, approximate)`, `Untrusted` (simulada). O
  disparador fica habilitado com `Off` ou `Ready` (FR-012). Em `Searching` e `ServiceDisabled`, a
  tela oferece "Capturar sem localização", que desliga a opção.
- **Rationale**: o cálculo puro é testável sem aparelho; a tela sem estado recebe só o resultado,
  seguindo a ordem de UI do CLAUDE.md.

## R7. Verificação: quando mostrar a localização

- **Decision**: o `VerifyImageUseCase` lê a localização dos bytes escolhidos só quando o resultado é
  `RegisteredOriginal` (SHA-256 idêntico a uma captura com assinatura e atestação válidas) e a
  inclui no resultado (`RegisteredOriginal.location`). Nos demais resultados (versão alterada,
  correspondência visual, adulterado, não registrada), a localização do arquivo não é lida nem
  mostrada. "Ver registro" a partir do `recordId` (sem arquivo) também não mostra localização.
- **Rationale**: só o arquivo idêntico ao registro tem a localização coberta pela assinatura
  (FR-016, FR-018). A spec permite não mostrar a localização de arquivos não idênticos (US2
  cenário 4: "se mostrada"); não mostrar é o mais simples e elimina o risco de parecer comprovada.
  Edições nunca têm localização (Q2), então `RegisteredEdited` não precisa ler.
- **Alternatives considered**: mostrar a localização de qualquer arquivo com rótulo "dado do
  arquivo, não comprovado" (mais estados e textos para um caso que o HashLens não produz).

## R8. Abrir no mapa

- **Decision**: botão "Ver no mapa" que dispara `ACTION_VIEW` com `geo:<lat>,<lon>?q=<lat>,<lon>`
  só no toque; `<queries>` no manifesto para o esquema `geo`, e o botão some se nenhum aplicativo
  atende (FR-019).
- **Rationale**: nenhum serviço de mapas é chamado sem ação da pessoa (princípios VI e VII); sem
  SDK de mapas no app.

## R9. Acervo: indicação "com localização"

- **Decision**: coluna `hasLocation: Boolean = false` em `LocalImageEntity` (Room 2 → 3 com
  `AutoMigration`), preenchida na captura. Só a flag; as coordenadas não vão para o banco.
- **Rationale**: o FR-015 e o aviso do editor (FR-022) só precisam saber se há localização; as
  coordenadas já estão no arquivo, e duplicá-las no banco aumentaria a exposição sem uso.
- **Alternatives considered**: ler o EXIF de cada arquivo ao montar a grade (I/O por célula, e o
  arquivo pode ter sido removido da galeria).

## R10. Edição

- **Decision**: o `EditRenderer` já recodifica a partir de pixels pelo `JpegEncoder` sem
  localização, então o FR-021 já vale; ganha um teste que garante isso. O editor mostra o aviso do
  FR-022 quando a imagem-pai está no acervo com `hasLocation = true`. Imagens de terceiros abertas
  para edição não têm linha no acervo e não mostram o aviso (a spec restringe o aviso ao acervo).
- **Rationale**: nenhuma mudança no fluxo de edição além do aviso; evita que uma mudança futura no
  encoder passe a copiar metadados sem perceber.

## R11. Documentos da 002 afetados

- **Decision**: a hashing-spec da 002 §5 ganha uma nota apontando para
  [contracts/exif-location.md](./contracts/exif-location.md): "sem tags GPS, exceto quando a pessoa
  liga a opção de localização (030)". A constituição não muda: o princípio VI já diz "não são
  gravados por padrão". O ux.md ganha os estados novos em §4.4, §4.6, §4.8 e §4.10 e o termo
  "localização" no glossário.
- **Rationale**: manter a referência normativa do arquivo final num lugar só.

## R12. Testes

- **Decision**:
  - Test-first (princípio IV, o arquivo final é a entrada do SHA-256): `ExifLocation` (escrita e
    leitura, hemisférios N/S/L/O, arredondamento, horário UTC, ausência de altitude e provedor) com
    vetores fixos em Robolectric, como o `JpegEncoderTest`; `JpegEncoder` sem localização continua
    sem nenhuma tag GPS (regressão do SC-001); `EditRenderer` sobre pai com localização gera arquivo
    sem GPS.
  - Unitários: `LocationStatus` (R6), validade (30 s, simulada), `VerifyImageUseCase` com e sem
    localização, `CaptureAndRegisterUseCase` gravando `hasLocation`.
  - Roborazzi: estados novos da câmera, explicação da permissão, bloco de localização no resultado,
    selo no acervo, aviso no editor.
  - No aparelho: roteiro do [quickstart.md](./quickstart.md) (captura real, simulada, SC-003 e
    SC-004).
