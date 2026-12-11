# Feature Specification: Localização Opcional na Captura

**Feature Branch**: `feature/030-gps-opcional-captura`

**Created**: 2026-12-10

**Status**: Draft

**Input**: User description: "incluir GPS opcional no EXIF da captura"

**Relação com a 002 e a 020**: hoje nenhuma captura carrega localização (002, hashing-spec §
"Arquivo final": "sem tags GPS"; constituição, princípio VI). Esta feature permite que a pessoa
escolha, antes de capturar, gravar a localização do aparelho no arquivo. A localização fica só no
arquivo: a rede continua recebendo apenas os identificadores já existentes (SHA-256, pHash,
assinatura), e como o SHA-256 é calculado sobre o arquivo final com os metadados (princípio I), a
localização gravada fica coberta pelo registro. O contrato, o payload assinado e o atestador não
mudam. Tudo o que não é citado aqui continua valendo como especificado na 002 e na 020.

## Clarifications

### Session 2026-12-10

- Q: O que acontece se a opção está ligada e não há localização válida no momento da captura? →
  A: A captura fica bloqueada até haver localização válida; a tela mostra que está aguardando, e a
  pessoa pode desligar a opção para capturar sem localização (US1 cenário 7, FR-012).
- Q: A imagem editada carrega a localização da imagem-pai? → A: Não. Edições nunca carregam
  localização; só o arquivo da captura original comprova o lugar (US3, FR-021).

## User Scenarios & Testing _(mandatory)_

### User Story 1 - Registrar uma foto com a localização de onde foi tirada (Priority: P1)

Uma pessoa precisa mostrar que uma foto foi tirada num lugar específico (por exemplo, o estado de
um imóvel, um dano num local, a presença numa obra). Antes de capturar, ela liga a opção de
incluir a localização. A foto é salva com a localização gravada no arquivo e registrada como
qualquer outra captura. Quando a opção fica desligada, que é o padrão, nada muda em relação ao
comportamento atual.

**Why this priority**: é o pedido central da feature. Sem ele, o HashLens não serve para casos em
que o lugar da captura é o que precisa ser comprovado.

**Independent Test**: com a opção ligada e localização disponível, capturar e registrar uma foto
e conferir, num leitor de metadados qualquer, que o arquivo da galeria traz as coordenadas, a
precisão e o horário da localização; com a opção desligada, capturar outra e conferir que o
arquivo não traz nenhuma informação de localização.

**Acceptance Scenarios**:

1. **Given** a tela de captura aberta pela primeira vez na sessão, **When** a pessoa olha a opção
   de localização, **Then** ela está desligada.
2. **Given** a opção desligada, **When** a pessoa captura e registra uma foto, **Then** o arquivo
   não contém nenhuma informação de localização, como hoje.
3. **Given** a opção ligada, a permissão de localização concedida e uma localização recente
   disponível, **When** a pessoa captura, **Then** o arquivo salvo na galeria contém as
   coordenadas, a precisão estimada e o horário em que a localização foi obtida, e o registro
   segue o fluxo normal.
4. **Given** a opção desligada e a permissão de localização nunca pedida, **When** a pessoa liga a
   opção pela primeira vez, **Then** o aplicativo explica que a localização ficará gravada no
   arquivo e será vista por quem receber a foto, e só então pede a permissão do sistema.
5. **Given** a pessoa nega a permissão de localização, **When** volta à tela de captura,
   **Then** a opção fica desligada, com uma explicação curta de que é preciso permitir a
   localização para usá-la, e a captura sem localização continua funcionando.
6. **Given** a opção ligada, **When** a pessoa está na tela de captura, **Then** ela vê se a
   localização já está disponível e com que precisão aproximada, antes de capturar.
7. **Given** a opção ligada e nenhuma localização recente disponível no momento da captura,
   **When** a pessoa tenta capturar, **Then** a captura fica bloqueada, a tela informa que está
   aguardando a localização e oferece desligar a opção para capturar sem localização; assim que
   houver localização válida, a captura é liberada sem outra ação da pessoa.
8. **Given** a localização vem de uma fonte simulada (aplicativo de localização falsa ou modo de
   desenvolvedor), **When** a pessoa captura com a opção ligada, **Then** a localização não é
   gravada e a pessoa é informada de que a localização do aparelho não é confiável.

---

### User Story 2 - A verificação mostra a localização registrada (Priority: P2)

Quem recebe o arquivo e o verifica no HashLens vê, além da classificação da 002 e da origem
atestada da 020, a localização gravada no arquivo, com o horário e a precisão, e sabe com clareza
o que isso comprova e o que não comprova.

**Why this priority**: a localização no arquivo só tem valor de prova se quem verifica a enxerga
junto com o registro e entende seus limites. O US1 já entrega um arquivo verificável por qualquer
leitor de metadados, então esta história vem em seguida.

**Independent Test**: verificar o arquivo do US1 e conferir que a localização aparece no
resultado com o texto de limites; verificar uma cópia do arquivo com a localização alterada num
editor de metadados e conferir que o resultado deixa de ser "Registrada" e não apresenta a
localização como comprovada.

**Acceptance Scenarios**:

1. **Given** um arquivo idêntico a um registro e com localização gravada, **When** ele é
   verificado, **Then** o resultado mostra as coordenadas, a precisão e o horário da localização
   como "localização informada pelo aparelho no momento do registro".
2. **Given** o resultado com localização, **When** a pessoa lê o texto sobre ela, **Then** o
   aplicativo explica em linguagem leiga que o registro comprova que a localização não foi
   alterada desde o registro, mas não que o aparelho estava de fato naquele lugar.
3. **Given** um arquivo registrado com localização em que só a localização foi alterada depois,
   **When** ele é verificado, **Then** o arquivo não confere com o registro (classificação da 002
   para arquivo que não é idêntico ao registrado) e a localização não é apresentada como
   comprovada.
4. **Given** um arquivo que não é idêntico a um registro, mas tem localização nos metadados (por
   exemplo, foto de outro aplicativo ou cópia recomprimida), **When** ele é verificado, **Then** a
   localização, se mostrada, aparece só como dado do arquivo, sem nenhuma indicação de que foi
   comprovada.
5. **Given** o resultado com localização, **When** a pessoa escolhe ver no mapa, **Then** o
   aplicativo abre o aplicativo de mapas do aparelho só depois desse toque, nunca
   automaticamente.
6. **Given** um arquivo registrado sem localização, **When** ele é verificado, **Then** o
   resultado não mostra nenhum campo de localização vazio, apenas o que já mostra hoje.

---

### User Story 3 - Edições de fotos com localização (Priority: P3)

Quando uma foto registrada com localização é editada no HashLens, o tratamento da localização na
imagem editada é previsível e explicado à pessoa.

**Why this priority**: as edições são um fluxo secundário ao da captura. A regra (edição nunca
carrega localização) coincide com o comportamento atual; o que esta história acrescenta é deixar
isso claro para a pessoa, para que ela não espere que a edição comprove o lugar.

**Independent Test**: editar uma foto registrada com localização, registrar a edição e conferir
que o arquivo editado não contém localização e que a pessoa foi avisada disso na edição.

**Acceptance Scenarios**:

1. **Given** uma foto registrada com localização, **When** a pessoa a edita e registra a edição,
   **Then** o arquivo editado não contém nenhuma informação de localização.
2. **Given** a pessoa abre o editor com uma foto do acervo registrada com localização, **When** a
   tela de edição aparece, **Then** o aplicativo informa que a imagem editada não levará a
   localização e que, para comprovar o lugar, deve ser apresentado o arquivo original.
3. **Given** uma imagem editada, **When** ela é verificada, **Then** o resultado não mostra
   localização; a genealogia continua apontando para a captura original como hoje, sem afirmar se
   ela tem ou não localização (essa informação está só no arquivo original, não na rede).

---

### Edge Cases

- A pessoa liga a opção, captura, e desliga o serviço de localização do aparelho antes da próxima
  captura: a opção continua ligada, mas a tela indica que a localização está indisponível e a
  captura fica bloqueada (US1 cenário 7) até a localização voltar ou a pessoa desligar a opção.
- A localização disponível é antiga (aparelho parado sem nova leitura): só é usada uma localização
  obtida até 30 segundos antes da captura; mais antiga que isso é tratada como indisponível.
- A precisão é muito ruim (por exemplo, só por rede, com centenas de metros): a localização é
  gravada com a precisão real, e a tela de captura e a verificação mostram essa precisão; o
  aplicativo não arredonda nem omite.
- A pessoa concede só a localização aproximada: a opção funciona, a precisão gravada reflete a
  aproximação e a tela de captura avisa que a localização é aproximada.
- O arquivo é compartilhado por um aplicativo que apaga os metadados (mensageiros, redes sociais):
  o arquivo deixa de ser idêntico ao registro e perde a localização, como já acontece hoje com
  qualquer metadado; a verificação segue a 002.
- Reenvio de uma captura com localização que falhou no registro: o arquivo da galeria é o mesmo, com
  a mesma localização; o reenvio não lê uma localização nova.
- Aparelho com root ou sistema modificado capaz de falsificar a localização sem que ela seja
  marcada como simulada: limite residual declarado. Esse aparelho já não consegue vínculo pela 020
  (boot verificado obrigatório), o que reduz mas não elimina o risco.
- A pessoa liga a opção e o aplicativo é fechado e reaberto: a opção volta a ficar desligada
  (FR-003).

## Requirements _(mandatory)_

### Functional Requirements

**Escolha e permissão**

- **FR-001**: A tela de captura MUST oferecer uma opção para incluir a localização na foto,
  visível antes do toque no botão de captura.
- **FR-002**: A opção MUST começar desligada.
- **FR-003**: A opção MUST voltar a ficar desligada sempre que o aplicativo é aberto de novo;
  enquanto o aplicativo continua aberto, ela mantém o último estado escolhido.
- **FR-004**: Na primeira vez que a pessoa liga a opção, o aplicativo MUST explicar, antes de pedir
  a permissão do sistema, que a localização fica gravada no arquivo, que qualquer pessoa que
  receber o arquivo poderá vê-la e que ela não é publicada na blockchain.
- **FR-005**: O aplicativo MUST pedir a permissão de localização somente quando a pessoa liga a
  opção, nunca na abertura do aplicativo nem em outras telas.
- **FR-006**: Se a permissão for negada ou revogada, a opção MUST ficar desligada e a captura sem
  localização MUST continuar disponível.

**Localização gravada**

- **FR-007**: Com a opção desligada, o arquivo final MUST NOT conter nenhuma informação de
  localização.
- **FR-008**: Com a opção ligada e uma localização válida, o arquivo final MUST conter latitude,
  longitude, precisão horizontal estimada e o horário em que a localização foi obtida, gravados
  antes do cálculo dos identificadores do registro.
- **FR-009**: Uma localização é válida para a captura somente se foi obtida até 30 segundos antes
  do toque no botão de captura e não vem de fonte simulada.
- **FR-010**: Se a localização vier de fonte simulada, o aplicativo MUST NOT gravá-la e MUST
  informar a pessoa.
- **FR-011**: Com a opção ligada, a tela de captura MUST mostrar o estado da localização
  (procurando, disponível com a precisão aproximada, aproximada, indisponível ou não confiável).
- **FR-012**: Com a opção ligada e sem localização válida, o aplicativo MUST bloquear a captura,
  informar que está aguardando a localização e permitir desligar a opção para capturar sem ela;
  MUST NOT salvar uma foto sem localização enquanto a opção estiver ligada.

**Registro**

- **FR-013**: O registro de uma captura com localização MUST seguir exatamente o fluxo atual
  (gravação na galeria, releitura e conferência do SHA-256, vínculo, assinatura e transação);
  MUST NOT mudar o contrato, o payload assinado, o atestador nem os dados publicados na rede.
- **FR-014**: A localização MUST NOT ser enviada ao atestador, ao nó da rede ou a qualquer outro
  serviço (princípios VI e VII).
- **FR-015**: O acervo MUST indicar quais imagens foram registradas com localização.

**Verificação**

- **FR-016**: Para um arquivo idêntico a um registro e com localização gravada, a verificação MUST
  mostrar coordenadas, precisão e horário da localização, identificados como informados pelo
  aparelho no momento do registro.
- **FR-017**: Junto da localização, a verificação MUST explicar que o registro comprova que a
  localização não foi alterada desde o registro, e não que o aparelho estava de fato naquele lugar
  (princípio V).
- **FR-018**: Para um arquivo que não é idêntico a um registro, a verificação MUST NOT apresentar a
  localização do arquivo como comprovada.
- **FR-019**: A verificação MUST oferecer abrir a localização no aplicativo de mapas do aparelho
  somente por ação explícita da pessoa.
- **FR-020**: A tela "Como funciona" MUST explicar a opção de localização, o que ela comprova e
  seus limites.

**Edição**

- **FR-021**: O arquivo de uma imagem editada MUST NOT conter localização, mesmo que a imagem-pai
  tenha.
- **FR-022**: Ao editar uma foto que o acervo indica ter localização, o aplicativo MUST avisar que a
  edição não levará a localização e que a comprovação do lugar depende do arquivo original.

### Key Entities _(include if feature involves data)_

- **Localização da captura**: latitude, longitude, precisão horizontal estimada (em metros) e
  horário em que foi obtida. Existe só dentro do arquivo da imagem; não tem registro próprio na
  rede.
- **Preferência de localização**: estado da opção na tela de captura (ligada ou desligada). Vale
  só enquanto o aplicativo está aberto.
- **Imagem local (acervo)**: ganha a indicação de que foi registrada com localização.

## Success Criteria _(mandatory)_

### Measurable Outcomes

- **SC-001**: Em 20 capturas com a opção desligada, nenhum arquivo contém informação de
  localização (100%).
- **SC-002**: Em 20 capturas ao ar livre com a opção ligada e localização disponível, todos os
  arquivos contêm a localização e são registrados com sucesso (100%), sem nenhuma recusa de
  registro atribuível à localização.
- **SC-003**: Em pelo menos 90% das capturas do SC-002, a distância entre a localização gravada e
  um ponto de referência medido no local é menor ou igual à precisão gravada.
- **SC-004**: Com localização já disponível, ligar a opção não aumenta em mais de 1 segundo o tempo
  entre o toque no botão de captura e a foto salva na galeria.
- **SC-005**: Em 10 capturas com localização simulada ativa, nenhuma localização é gravada (100%)
  e a pessoa é informada em todas.
- **SC-006**: Em 10 arquivos registrados com localização em que só a localização foi alterada
  depois, nenhum é apresentado como "Registrada" com localização comprovada (100%).
- **SC-007**: Em teste com pelo menos 5 pessoas, ao menos 4 conseguem dizer, depois de ver uma
  verificação com localização, que ela não prova sozinha que o aparelho esteve naquele lugar.

## Assumptions

- A localização é a do próprio aparelho no momento da captura, obtida pelo sistema; não há entrada
  manual de endereço ou coordenadas.
- O valor de prova vem do vínculo entre arquivo e registro que já existe: o SHA-256 cobre os
  metadados, então a localização gravada não pode ser alterada sem quebrar o registro. Não é
  necessário publicar a localização ou um hash dela separadamente.
- O princípio VI ("Metadados de localização (GPS) não são gravados por padrão") é respeitado por
  a opção começar desligada e voltar a ficar desligada a cada abertura; não é preciso emendar a
  constituição. A documentação de hashing da 002 ("sem tags GPS") passa a valer como "sem tags GPS,
  exceto quando a pessoa escolhe incluir a localização".
- A detecção de localização simulada usa a marcação fornecida pelo próprio sistema; aparelhos com
  sistema modificado podem burlá-la (limite residual declarado, mitigado pela exigência de boot
  verificado da 020).
- A janela de 30 segundos para uma localização ser considerada recente é suficiente para uma
  pessoa parada ou caminhando; capturas em veículos rápidos ficam fora do escopo de precisão.
- Altitude, direção da câmera e velocidade ficam fora do escopo.
