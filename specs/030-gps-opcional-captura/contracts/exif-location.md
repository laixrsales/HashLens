# Contrato: Localização no EXIF da Captura

**Feature**: 030 | Complementa a hashing-spec da 002 §5 (codificação JPEG de saída).

Este documento define as únicas tags de localização que o HashLens grava, quando a opção de
localização está ligada (FR-008), e como a verificação as lê (FR-016). Com a opção desligada, a
hashing-spec §5 vale sem mudança: o arquivo não tem nenhuma tag do IFD GPS (FR-007).

## 1. Momento da gravação

As tags do §2 são gravadas pelo mesmo passo que grava `DateTimeOriginal`, `OffsetTimeOriginal`,
`Software` e `Orientation`, **antes** do cálculo do SHA-256 e do pHash. O pHash não depende do EXIF
(é calculado sobre os pixels decodificados), e o SHA-256 cobre as tags (research R1).

## 2. Tags gravadas

| Tag                    | Valor                                                                                     |
| ---------------------- | ----------------------------------------------------------------------------------------- |
| `GPSVersionID`         | `2.3.0.0`                                                                                 |
| `GPSLatitudeRef`       | `N` se latitude ≥ 0, senão `S`                                                            |
| `GPSLatitude`          | `\|lat\|` em graus, minutos e segundos: `g/1,m/1,s/1000` (segundos arredondados a 0,001″) |
| `GPSLongitudeRef`      | `E` se longitude ≥ 0, senão `W`                                                           |
| `GPSLongitude`         | `\|lon\|`, mesmo formato da latitude                                                      |
| `GPSHPositioningError` | precisão horizontal informada pelo sistema, em metros, `d/10`, arredondada **para cima**  |
| `GPSDateStamp`         | data UTC do horário da localização, `yyyy:MM:dd`                                          |
| `GPSTimeStamp`         | hora UTC do horário da localização, `h/1,m/1,s/1` (segundos truncados)                    |
| `GPSMapDatum`          | `WGS-84`                                                                                  |

Regras:

- O "horário da localização" é o momento em que o sistema obteve a posição, não o da captura. A
  diferença entre os dois é no máximo 30 s (FR-009) e fica visível comparando com
  `DateTimeOriginal`.
- Quando o arredondamento dos segundos chega a 60″ (`60000/1000`), ele se propaga para minutos e
  graus (ex.: 59,9996″ → minuto seguinte, `0/1000`).
- A precisão é arredondada para cima para nunca parecer melhor do que a informada. Sem precisão
  informada pelo sistema, a localização é tratada como inválida e não é gravada.
- **Não** são gravadas: altitude, velocidade, direção (`GPSImgDirection`), `GPSProcessingMethod`
  (nome do provedor), satélites ou qualquer outra tag do IFD GPS.

## 3. Validade da localização (FR-009, research R3)

Uma localização só é gravada se, no toque do disparador:

1. foi recebida há no máximo 30 s (relógio monotônico do sistema);
2. não está marcada como simulada pelo sistema;
3. tem precisão horizontal informada.

Caso contrário, a captura fica bloqueada (FR-012); nunca é salvo um arquivo sem localização com a
opção ligada.

## 4. Leitura na verificação (FR-016, FR-018, research R7)

- A localização é lida dos bytes do arquivo escolhido **somente** quando o resultado é "Registrada –
  original" (SHA-256 idêntico a uma captura com assinatura e atestação válidas).
- É lida com sucesso se `GPSLatitude`, `GPSLatitudeRef`, `GPSLongitude` e `GPSLongitudeRef`
  existem e são válidos. `GPSHPositioningError` e o horário são opcionais na leitura (arquivo
  gravado pelo HashLens sempre os tem, mas a leitura não falha sem eles).
- Arquivo registrado sem as tags → resultado sem localização, sem campo vazio (US2 cenário 6).
- Em qualquer outro resultado, a localização não é lida nem exibida.

## 5. Exibição

- Coordenadas em graus decimais com 6 casas e ponto decimal (ex.: `-20.757125, -42.874461`),
  independentemente do idioma do aparelho, para poderem ser copiadas.
- Precisão: "± N m" (inteiro, arredondado para cima); acima de 1000 m, "± N km" com 1 casa.
- Horário da localização: no fuso do aparelho que verifica, no formato de data/hora já usado no
  resultado.

## 6. Vetores de teste

Os testes do `ExifLocation` (research R12) usam pelo menos estes casos, com o arquivo gerado
relido por `ExifInterface` e conferido tag a tag:

| Caso                         | Entrada (lat, lon, precisão, horário UTC)             | Esperado                                                                                      |
| ---------------------------- | ----------------------------------------------------- | --------------------------------------------------------------------------------------------- |
| Viçosa (S, W)                | -20.757125, -42.874461, 4.32 m, 2026-12-10 13:05:07.9 | `S` `20/1,45/1,25650/1000`; `W` `42/1,52/1,28060/1000`; `44/10`; `2026:12:10`; `13/1,5/1,7/1` |
| Hemisfério N, E              | 48.858370, 2.294481, 12.0 m, 2026-01-01 00:00:00      | `N` `48/1,51/1,30132/1000`; `E` `2/1,17/1,40132/1000`; `120/10`                               |
| Propagação do arredondamento | 10.9999999, 0.0, 3.0 m, —                             | `N` `11/1,0/1,0/1000`; `E` `0/1,0/1,0/1000`                                                   |
| Opção desligada              | —                                                     | nenhuma tag do IFD GPS                                                                        |

Os valores esperados são conferidos uma vez com `exiftool` e fixados no teste (golden).
