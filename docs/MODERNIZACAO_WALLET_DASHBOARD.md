# Modernização do dashboard com carteira e MetaMask

## Visão geral
Este fluxo foi pensado para deixar a experiência mais profissional, clara e fácil de manter. A ideia é simples:

- o usuário vê um painel elegante
- a carteira conecta facilmente com a MetaMask
- a rede correta é validada antes de continuar
- o saldo da carteira aparece de forma visual
- a cobrança de gás fica explicada de forma transparente
- o fluxo para admin e usuário fica separado, sem confusão

## O que muda na tela
Antes, os campos mostravam apenas valores fixos sem contexto. Agora, a tela passa a se comportar assim:

- Se a carteira não estiver conectada:
  - aparece um convite para conectar a MetaMask
  - a mensagem explica que não há cobrança para conectar
  - o usuário entende que gas só aparece em transações reais

- Se a carteira estiver conectada:
  - aparece o endereço resumido
  - aparece o saldo em MATIC
  - aparece a rede atual
  - os valores do dashboard passam a ficar mais claros e confiáveis

- A carteira não é conectada automaticamente:
  - cada pessoa precisa clicar no botão da MetaMask
  - cada conta Mifica pode vincular várias carteiras
  - cada carteira só pode estar vinculada a uma conta Mifica
  - depois da primeira vinculação, a pessoa ainda precisa clicar para conectar em cada sessão

## Como funciona o fluxo
### 1. A pessoa entra na tela
Ela vê o painel com o status da carteira.

Se não houver conexão, o app mostra:
- “Conectar MetaMask”
- explicação de que é fácil e seguro
- aviso de que conectar não custa gas

### 2. O usuário clica em conectar
A MetaMask abre e solicita permissão para acessar a carteira. O app não abre a MetaMask nem seleciona uma conta sozinho.

Na primeira vinculação, a MetaMask também pede uma assinatura de confirmação. Ela prova que a pessoa controla a carteira, mas não envia uma transação nem cobra gas.

O vínculo fica salvo na conta Mifica. A pessoa pode adicionar carteiras adicionais e escolher qual delas conectar. Para proteger a identidade, o mesmo endereço não pode ser associado a outra conta.

### 3. O sistema valida a rede
O app verifica se a carteira está na rede Polygon.

Se estiver em outra rede, ele informa para trocar para Polygon.

### 4. O saldo aparece
Assim que a carteira estiver ativa, o dashboard mostra:
- saldo atual da carteira
- saldo do usuário/admin no contexto do sistema
- total movimentado
- última transação

## Taxa de gas: existe cobrança?
### Conectar e vincular a carteira
Não. Conectar e assinar a mensagem de confirmação não enviam uma transação e não cobram gas.

### Ver saldo / ler dados da blockchain
Também não cobra gas.

### Assinar uma transação ou mandar uma ação para a blockchain
Sim, nesse caso costuma haver cobrança de gas.

Ou seja:
- conectar = sem gas
- consultar saldo = sem gas
- enviar transação = pode haver gas

Isso é uma regra da blockchain e não do app.
O app apenas informa o usuário antes da ação.

## Como o layout fica
### Para usuário
- cartão de carteira conectada
- saldo atual em MATIC
- resumo de valor total
- total movimentado
- indicação clara da rede
- botão para atualizar a carteira

### Para administrador
- mesmo painel de carteira
- saldo da conta administrativa
- visão de movimentações e transações
- controle mais claro da operação e do status da rede

## Fases da modernização aplicada
### Fase 1 — UX e clareza
Foi criado um estado visual de carteira não conectada e conectada.

Objetivo:
- deixar o layout profissional
- evitar confusão sobre conexão
- deixar claro quanto ao gas

### Fase 2 — conexão manual da carteira
A MetaMask só é aberta depois que a pessoa clica no botão. O sistema não busca contas autorizadas automaticamente.

Objetivo:
- conectar com poucos passos, sempre por ação da pessoa
- detectar se a extensão existe
- capturar conta e saldo após autorização explícita

### Fase 2.1 — vínculo de várias carteiras
Cada conta Mifica pode ter várias carteiras vinculadas. Na primeira vez que adiciona uma carteira, uma mensagem assinada comprova a posse; o servidor guarda o endereço e impede que ele seja repetido em outra conta.

Objetivo:
- manter a relação entre perfil e cada carteira mesmo após sair e voltar ao sistema
- permitir escolher qual carteira usar numa operação compatível
- evitar que outra carteira seja usada acidentalmente naquela conta
- não pedir gas para fazer o vínculo

### Fase 3 — validacão da rede
A lógica valida se o usuário está na rede correta.

Objetivo:
- evitar erros de rede
- reduzir falhas e frustração do usuário

### Fase 4 — leitura do saldo e atualização em tempo real
O app lê o saldo da conta conectada e atualiza quando a carteira muda.

Objetivo:
- manter as informações sempre atualizadas
- refletir contas e rede em execução real

### Fase 5 — painel financeiro mais profissional
Os valores ficam expostos em um bloco visual melhor, com texto e contexto claros.

Objetivo:
- melhorar a experiência
- transmitir confiança
- facilitar compreensão para quem usa o sistema

### Fase 6 — operacao de admin
A área administrativa continua funcionando, mas agora o dashboard também entrega uma visão mais moderna da carteira.

Objetivo:
- manter a operação
- não quebrar o fluxo atual
- melhorar a percepção do sistema

## O que não foi feito de forma pesada
Foi escolhido um desenho simples e fácil de manter:

- sem criar estrutura complexa demais
- sem vários componentes novos para cada detalhe
- sem regras de blockchain difíceis de manter
- sem customização excessiva em arquiteturas pesadas

Isso reduz custo de manutenção e mantém a solução estável.

## Regras para continuar com segurança
- sempre verificar se a MetaMask está disponível
- sempre checar a rede antes de ações sensíveis
- informar claramente quando a ação exige gas
- separar leitura de transação
- manter a experiência visual clara para usuário e admin

## Resumo prático
A modernização foi aplicada para deixar o dashboard com uma visão profissional de carteira, em vez de valores genéricos sem contexto.

- agora o sistema:
- conecta a MetaMask apenas após clique
- permite várias carteiras vinculadas a cada conta Mifica
- identifica a carteira do usuário
- permite alternar a carteira ativa após clique e autorização
- mostra saldo e rede
- explica que a assinatura de vínculo não custa gas e que transações podem custar
- deixa a experiência mais moderna e confiável

## Banco de produção
A migration V2 existente não foi alterada para evitar problemas de checksum caso já tenha sido aplicada. A nova migration V3 cria a tabela de carteiras e copia os endereços já existentes.

No perfil de testes, o schema continua sendo criado pelo Hibernate e o Flyway fica desativado. Em produção o Flyway permanece ativo: a V3 será aplicada ao banco real quando a nova versão do backend for implantada e inicializada. Nenhum deploy foi iniciado nesta etapa.

## Próximo passo sugerido
A próxima etapa ideal é ligar a carteira selecionada ao fluxo de pagamento existente e mostrar a confirmação e o custo estimado antes de enviar uma transação.

Esses passos deixam o sistema pronto para evoluir sem precisar refazer a base.
