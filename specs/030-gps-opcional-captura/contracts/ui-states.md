# Contrato: Estados e Textos de Interface

**Feature**: 030 | Delta do `docs/referencia/ux.md` (§4.1, §4.4, §4.6, §4.8, §4.10 e §6).

Sem nova direção visual: reutiliza tema, ícones Material (`LocationOn`, `LocationOff`,
`LocationSearching`, `WrongLocation`) e componentes existentes (`StatusBadge`, `Section`, `Fact`,
`ErrorState`). Textos em pt-BR são propostas para revisão da autora junto com os previews.

## 1. Câmera (ux.md §4.4) — FR-001, FR-002, FR-011, FR-012

Controle novo na barra superior, ao lado do flash: botão de alternância "Localização" com ícone e
rótulo de acessibilidade ("Incluir localização na foto: desligado/ligado"). Com a opção ligada,
aparece uma faixa de status logo acima do disparador, no lugar da indicação "a foto será
registrada" (que volta a aparecer quando o status é `Ready`, abaixo da faixa).

| `LocationStatus`                     | Ícone               | Faixa (texto)                                                          | Disparador | Ação na faixa              |
| ------------------------------------ | ------------------- | ---------------------------------------------------------------------- | ---------- | -------------------------- |
| `Off`                                | `LocationOff`       | — (sem faixa)                                                          | habilitado | —                          |
| `Searching`                          | `LocationSearching` | "Procurando sua localização…"                                          | bloqueado  | "Capturar sem localização" |
| `Ready(precisão, approximate=false)` | `LocationOn`        | "Localização pronta · ± 8 m"                                           | habilitado | —                          |
| `Ready(precisão, approximate=true)`  | `LocationOn`        | "Localização aproximada · ± 1,6 km"                                    | habilitado | —                          |
| `ServiceDisabled`                    | `LocationOff`       | "A localização do aparelho está desligada."                            | bloqueado  | "Capturar sem localização" |
| `Untrusted`                          | `WrongLocation`     | "A localização deste aparelho não é confiável (localização simulada)." | bloqueado  | "Capturar sem localização" |

- "Capturar sem localização" desliga a opção (FR-012); não tira a foto sozinho.
- O disparador bloqueado tem descrição de acessibilidade "Aguardando localização".
- Ao passar de `Searching` para `Ready`, o disparador é liberado sem outra ação (US1 cenário 7) e o
  leitor de tela anuncia "Localização pronta".
- `Untrusted` com a opção ligada: a localização simulada nunca é gravada (FR-010).

## 2. Explicação antes da permissão — FR-004, FR-005, FR-006

Diálogo ao ligar a opção sem permissão concedida:

- **Título**: "Incluir a localização na foto?"
- **Texto**: "A localização de onde você está fica gravada dentro do arquivo da foto. Qualquer
  pessoa que receber o arquivo poderá ver esse lugar. A localização não é publicada na blockchain;
  o registro só garante que ela não foi alterada depois."
- **Ações**: "Continuar" (pede a permissão do sistema) · "Agora não" (opção continua desligada).

Depois do pedido:

| Resultado             | Efeito                                                                                                    |
| --------------------- | --------------------------------------------------------------------------------------------------------- |
| Precisa ou aproximada | Opção ligada; status `Searching`.                                                                         |
| Negada                | Opção desligada; aviso curto: "Para incluir a localização, permita o acesso à localização." + "Permitir". |
| Negada de vez         | Opção desligada; mesmo aviso + "Abrir configurações".                                                     |

## 3. Resultado da verificação (ux.md §4.8) — FR-016 a FR-019

Só em "Registrada – original" com localização no arquivo (contracts/exif-location.md §4). Nova
seção de fatos, depois dos fatos do registro e antes de "Ver histórico da imagem":

- **Título da seção**: "Localização"
- **Fatos**: "Coordenadas" `-20.757125, -42.874461` (copiável) · "Precisão" "± 5 m" · "Obtida em"
  data/hora.
- **Frase obrigatória** (FR-017): "Informada pelo aparelho no momento do registro. O registro
  garante que ela não foi alterada desde então, mas não comprova sozinho que o aparelho estava
  nesse lugar."
- **Ação**: "Ver no mapa" (abre o aplicativo de mapas; ausente se nenhum atende o esquema `geo`).

Os demais estados do resultado não mudam e não mostram localização.

## 4. Editor (ux.md §4.6) — FR-022

Com a imagem-pai no acervo e `hasLocation = true`, faixa informativa no topo do editor (mesma
família visual da faixa "Registrada originalmente por…"):

> "A versão editada não terá a localização. Para comprovar o lugar, apresente a foto original."

## 5. Meu acervo (ux.md §4.10) — FR-015

Célula de imagem com `hasLocation = true` ganha o ícone `LocationOn` pequeno junto do selo de
status, com descrição de acessibilidade "Com localização". Sem filtro novo.

## 6. Como funciona (ux.md §4.1) — FR-020

Um parágrafo novo:

> "Se precisar mostrar onde a foto foi tirada, ligue a localização na câmera antes de fotografar.
> Ela fica gravada no arquivo e o registro garante que não foi alterada depois. A localização vem
> do celular e pode estar errada ou ter sido falsificada em aparelhos modificados, por isso ela
> não comprova sozinha que você estava lá."

## 7. Glossário (ux.md §6)

- **Localização**: coordenadas do aparelho gravadas no arquivo da foto quando a opção está ligada;
  não são publicadas na blockchain.

## 8. Previews obrigatórios (Roborazzi)

Câmera: cada linha da tabela do §1, em claro e escuro e com fonte ampliada; diálogo do §2; avisos
de permissão negada. Resultado: original com localização (com e sem "Ver no mapa"), original sem
localização. Editor: com a faixa do §4. Acervo: célula com e sem localização. Como funciona: página
com o parágrafo novo.
