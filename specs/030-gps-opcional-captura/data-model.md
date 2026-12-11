# Data Model: Localização Opcional na Captura

**Feature**: [spec.md](./spec.md) | **Research**: [research.md](./research.md)

Nenhuma mudança on-chain: `ImageRecord`, `Device`, eventos e payload de assinatura ficam como na 020. As entidades abaixo são do app.

## 1. `CaptureLocation` (domínio, novo)

Localização válida no momento da captura, passada do ViewModel ao caso de uso e ao encoder.

| Campo            | Tipo      | Regra                                           |
| ---------------- | --------- | ----------------------------------------------- |
| `latitude`       | `Double`  | −90..90                                         |
| `longitude`      | `Double`  | −180..180                                       |
| `accuracyMeters` | `Float`   | > 0 (obrigatória; sem precisão, não é válida)   |
| `fixedAt`        | `Instant` | horário em que o sistema obteve a posição (UTC) |

Criada só a partir de uma localização do sistema que passa nas regras de
[contracts/exif-location.md](./contracts/exif-location.md) §3 (≤ 30 s, não simulada, com
precisão). Não é persistida: existe só durante a captura e, depois, dentro do arquivo.

## 2. `FileLocation` (domínio, novo)

Localização lida do arquivo na verificação (contracts/exif-location.md §4).

| Campo            | Tipo       | Regra                                  |
| ---------------- | ---------- | -------------------------------------- |
| `latitude`       | `Double`   | obrigatório                            |
| `longitude`      | `Double`   | obrigatório                            |
| `accuracyMeters` | `Float?`   | `null` se a tag não existe             |
| `fixedAt`        | `Instant?` | `null` se data ou hora GPS não existem |

## 3. `VerificationResult.RegisteredOriginal` (alterado)

Ganha `location: FileLocation? = null`. Preenchido só pelo fluxo de verificação por arquivo
(`VerifyImageUseCase.invoke(bytes)`); `verifyRecord(id)` deixa `null`. Os demais resultados não
mudam (research R7).

## 4. `LocalImageEntity` (alterado; Room 2 → 3)

| Campo nova    | Tipo      | Padrão  | Regra                                                                          |
| ------------- | --------- | ------- | ------------------------------------------------------------------------------ |
| `hasLocation` | `Boolean` | `false` | `true` só para capturas gravadas com `CaptureLocation`; edições sempre `false` |

Migração automática (`AutoMigration(from = 2, to = 3)`), com `@ColumnInfo(defaultValue = "0")`:
linhas existentes ficam `false`, o que é correto (nenhuma captura anterior tem localização).

## 5. `LocationOptIn` (estado em memória, novo)

`@Singleton` com `StateFlow<Boolean>`, inicial `false` (FR-002). Não é persistido: volta a `false`
quando o processo do app é encerrado (FR-003). Alterado pela câmera (ligar/desligar,
"Capturar sem localização", permissão negada).

## 6. `LocationStatus` (estado de tela, novo)

Derivado de: opção (`LocationOptIn`), permissão (nenhuma / aproximada / precisa), serviço de
localização do aparelho (ligado/desligado) e última localização recebida.

```text
opção desligada                               → Off
opção ligada, sem permissão                   → NeedsPermission   (mostra diálogo; resultado volta a Off ou segue)
opção ligada, serviço desligado               → ServiceDisabled
opção ligada, última localização simulada     → Untrusted
opção ligada, sem localização válida (≤ 30 s) → Searching
opção ligada, localização válida              → Ready(accuracyMeters, approximate = !permissãoPrecisa)
```

Transições relevantes: `Searching → Ready` libera o disparador sem ação da pessoa;
`Ready → Searching` quando a última localização passa de 30 s sem nova leitura; qualquer estado →
`Off` por "Capturar sem localização" ou ao desligar a opção. Disparador habilitado só em `Off` e
`Ready` (FR-012).

## 7. Fluxo de dados da captura

```text
CaptureViewModel ──(toque, status Ready)──► CaptureLocation? (revalidada no toque)
      │
      ▼
CaptureAndRegisterUseCase(photo, rotation, wallet, location)
      │ encoder.encode(bitmap, rotation, capturedAt, location)   ← tags GPS antes do SHA-256
      │ SHA-256, pHash, galeria, releitura (inalterado)
      ▼
LocalImageEntity(hasLocation = location != null) → registro igual à 020
```
