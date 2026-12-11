# Quickstart: Localização Opcional na Captura

**Feature**: [spec.md](./spec.md) | **Plan**: [plan.md](./plan.md)

Roteiro de validação da 030. Pré-requisitos de ambiente (deploy de desenvolvimento, atestador,
carteira, `adb reverse`) são os do quickstart da 020 §2 e §3; esta feature não muda contrato nem
atestador.

## 1. Pré-requisitos

- Aparelho de testes já vinculado na 020, com GPS e acesso à área externa.
- `exiftool` no computador (`sudo apt install libimage-exiftool-perl`) para ler os metadados.
- Para o SC-005: um aplicativo de localização simulada instalado e escolhido em
  Opções do desenvolvedor → "Selecionar app de local fictício".
- Para o SC-003: um ponto de referência com coordenadas conhecidas (ex.: marco geodésico ou ponto
  medido com um receptor de referência), anotado antes do teste.

## 2. Testes automatizados

```bash
cd android && ./gradlew :app:testDebugUnitTest          # ExifLocation, LocationStatus, casos de uso
cd android && ./gradlew :app:recordRoborazziDebug       # estados de contracts/ui-states.md §8
```

Esperado: todos verdes; PNGs novos em `app/build/outputs/roborazzi/` para revisão da autora.

Os instrumentados (`connectedDebugAndroidTest`) apagam acervo, chave e carteira do aparelho: rodar
só depois dos roteiros do §3.

## 3. Roteiros no aparelho

Para baixar a foto da galeria e ler as tags:

```bash
adb pull "/sdcard/Pictures/HashLens/<arquivo>.jpg" /tmp/hl.jpg
exiftool -gps:all -a -G1 /tmp/hl.jpg
```

| #   | Roteiro                                                                                             | Esperado                                                                                           | Cobre             |
| --- | --------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------- | ----------------- |
| 1   | Abrir o app recém-iniciado, ir à câmera.                                                            | Opção de localização desligada.                                                                    | US1-1, FR-002     |
| 2   | Capturar e registrar com a opção desligada; `exiftool` no arquivo.                                  | Nenhuma tag GPS.                                                                                   | US1-2, FR-007     |
| 3   | Com a permissão nunca pedida, ligar a opção.                                                        | Diálogo de contracts/ui-states.md §2 antes do pedido do sistema.                                   | US1-4, FR-004/005 |
| 4   | Negar a permissão.                                                                                  | Opção desligada, aviso com "Permitir"; captura sem localização funciona.                           | US1-5, FR-006     |
| 5   | Conceder precisa; ao ar livre, aguardar "Localização pronta"; capturar e registrar; `exiftool`.     | Tags do contracts/exif-location.md §2 e nada além delas; registro confirmado.                      | US1-3, FR-008/013 |
| 6   | Com a opção ligada, desligar a localização do aparelho; tentar capturar.                            | Faixa "localização desligada", disparador bloqueado; "Capturar sem localização" desliga a opção.   | US1-7, FR-012     |
| 7   | Em ambiente fechado, ligar a opção e esperar sem sinal.                                             | "Procurando…" e disparador bloqueado; ao obter sinal, libera sozinho.                              | US1-7, FR-011     |
| 8   | Ativar a localização simulada; ligar a opção.                                                       | Status "não confiável", disparador bloqueado, nenhuma foto salva com localização.                  | US1-8, FR-010     |
| 9   | Fechar o app (remover dos recentes) e abrir de novo.                                                | Opção desligada.                                                                                   | FR-003            |
| 10  | Verificar no HashLens o arquivo do roteiro 5.                                                       | "Registrada – original" com seção Localização, frase do FR-017 e "Ver no mapa" (abre só ao toque). | US2-1/2/5         |
| 11  | Alterar só a latitude do arquivo do roteiro 5 (`exiftool -GPSLatitude=…`) e verificar.              | Não é "Registrada – original"; nenhuma localização exibida.                                        | US2-3, FR-018     |
| 12  | Verificar o arquivo do roteiro 2.                                                                   | "Registrada – original" sem seção Localização.                                                     | US2-6             |
| 13  | Abrir no editor a foto do roteiro 5; aplicar um filtro; registrar; `exiftool` e verificar a versão. | Faixa do FR-022 no editor; arquivo editado sem tags GPS; resultado sem localização.                | US3-1/2/3, FR-021 |
| 14  | Abrir o acervo.                                                                                     | Ícone de localização só na foto do roteiro 5.                                                      | FR-015            |
| 15  | Abrir "Como funciona".                                                                              | Parágrafo de contracts/ui-states.md §6.                                                            | FR-020            |

## 4. Critérios de sucesso

| SC     | Procedimento                                                                                                                                                                               | Registro                                |
| ------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | --------------------------------------- |
| SC-001 | 20 capturas com a opção desligada; `exiftool -gps:all` em todas.                                                                                                                           | `docs/resultados/sc-030-localizacao.md` |
| SC-002 | 20 capturas ao ar livre com a opção ligada; conferir tags e registro confirmado.                                                                                                           | idem                                    |
| SC-003 | Nas 20 do SC-002, feitas sobre o ponto de referência: distância (Haversine) entre gravado e referência ≤ precisão gravada em ≥ 18.                                                         | idem, com a tabela de distâncias        |
| SC-004 | Métrica nova `captura_ate_galeria` (`MetricsLogger`, do toque no disparador até a foto salva na galeria), 20 capturas com a opção desligada e 20 em `Ready`; diferença das medianas ≤ 1 s. | idem                                    |
| SC-005 | 10 tentativas com localização simulada: nenhuma foto com localização e aviso em todas.                                                                                                     | idem                                    |
| SC-006 | 10 arquivos do SC-002 com só a localização alterada: nenhum "Registrada – original" com localização.                                                                                       | idem                                    |
| SC-007 | 5 pessoas veem o resultado do roteiro 10 e respondem "isso prova que a foto foi tirada lá?"; ≥ 4 respondem que não sozinho.                                                                | idem                                    |
