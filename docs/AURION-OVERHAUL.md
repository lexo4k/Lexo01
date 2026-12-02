# AURION IA — plano de reformulação

## Direção do produto

AURION é um assistente pessoal Android, com identidade e memória persistentes. O produto terá dois modos integrados:

- **Local/offline:** inferência GGUF no próprio aparelho, sem exigir internet.
- **Conectado:** ferramentas online, pesquisa e serviços remotos, preservando a mesma conversa e memória.

Minecraft foi removido do escopo do produto.

## Princípio central: continuidade

Uma troca de rede, atualização de modelo ou atualização do aplicativo não pode apagar a conversa em andamento.

Toda operação de manutenção deve:
1. Persistir a conversa e o estado da sessão antes de começar.
2. Executar em segundo plano e sem bloquear a interface.
3. Ser cancelável quando ainda não tiver sido aplicada.
4. Validar arquivos antes de ativá-los.
5. Ativar a nova versão de forma atômica.
6. Manter cópia de recuperação até confirmar inicialização saudável.
7. Restaurar a versão anterior se a ativação falhar.

## Arquitetura proposta

### 1. Conversation Core
Responsável por identidade, contexto de conversa, histórico e roteamento de solicitações. A interface não deve ser dona do histórico nem da sessão.

### 2. Persistent Memory
Armazenamento local estruturado, versionado e migrável. Conversas recentes, fatos explicitamente guardados, preferências e memórias resumidas devem ser categorias distintas. Backup e restauração precisam ser testáveis.

### 3. Model Runtime
Interface única para motores de inferência. O runtime local GGUF é um provedor; provedores conectados são outros. A camada de roteamento seleciona o provedor conforme disponibilidade, preferência e capacidade, sem reiniciar a conversa.

### 4. Connectivity Manager
Observa conectividade e disponibilidade dos provedores. Mudanças de rede não devem destruir o estado da sessão. Se o modo online cair, a conversa pode continuar localmente quando houver modelo compatível instalado; se não houver, a interface deve informar a limitação sem descartar o texto digitado.

### 5. Voice I/O
Reconhecimento e síntese de voz desacoplados do motor de conversa. Uma falha ou troca de provedor não deve reiniciar a sessão de áudio inteira sem necessidade.

### 6. Tool Runtime
Ferramentas isoladas por permissões e escopo. A IA pode propor tarefas; ações externas sensíveis exigem confirmação explícita. Código gerado não é executado automaticamente.

### 7. Update Manager
Dois trilhos independentes:
- **Conteúdo e componentes:** modelos GGUF, prompts, configurações e módulos de dados podem ser baixados, verificados e trocados em segundo plano.
- **Aplicativo Android:** o APK pode ser baixado e validado em segundo plano. A instalação final deve respeitar o instalador do Android e a confirmação exigida pelo sistema; um app comum não pode substituir silenciosamente seu próprio APK nem atualizar seu processo sem interrupção.

Atualizações do app são preparadas enquanto a conversa continua. A instalação fica pendente para um momento seguro, preservando dados e retomando a sessão após a reinicialização.

## Protocolo de atualização

Cada release deve ter:
- versão semântica e código de versão monotônico;
- URL HTTPS;
- tamanho esperado;
- SHA-256;
- assinatura digital do manifesto ou artefato, verificada por chave pública incorporada ao app;
- versão mínima compatível e notas de migração;
- canal stable/beta e política de rollback.

Fluxo:
1. Consultar manifesto por HTTPS em trabalho agendado.
2. Comparar versão e compatibilidade.
3. Baixar para arquivo temporário, sem substituir a versão ativa.
4. Verificar tamanho, SHA-256 e assinatura.
5. Validar pacote e versão.
6. Guardar a sessão e criar backup dos dados sujeitos a migração.
7. Para componentes internos, ativar por troca atômica e health check.
8. Para APK, abrir o fluxo oficial de instalação do Android; não contornar o consentimento do sistema.
9. Manter rollback até o primeiro início saudável.
10. Registrar resultado localmente e permitir pausar atualizações automáticas.

## Regras de segurança

- Nunca executar código recebido de uma resposta da IA como atualização.
- Nunca aceitar APK sem assinatura válida do mesmo certificado de distribuição.
- Nunca apagar memória ou histórico durante atualização.
- Não enviar conversa ou memória para serviços remotos sem uma função que justifique o envio e sem transparência ao usuário.
- Guardar tokens em armazenamento seguro; não em arquivos de configuração ou logs.
- Aplicar limites de tamanho, timeout, espaço livre e consumo de bateria/dados.
- Permitir desativar atualização automática e escolher Wi-Fi apenas.

## Critérios de aceite

- Alternar entre offline e online mantém o mesmo ID de conversa e histórico.
- Perda de internet não apaga texto digitado nem mensagens já salvas.
- Download interrompido pode ser retomado ou descartado sem corromper o modelo ativo.
- Modelo novo só é ativado depois de validação; falha restaura o modelo anterior.
- Atualização do APK nunca é anunciada como instalada antes da confirmação do Android.
- Após atualização, histórico, memórias e configurações permanecem disponíveis.
- Testes cobrem falta de espaço, rede interrompida, hash incorreto, assinatura inválida, migração falha e rollback.

## Ordem de implementação

1. Inventariar e separar o código atual em módulos; remover o código e as permissões exclusivos de Minecraft.
2. Extrair Conversation Core e persistência da Activity/WebView.
3. Definir contratos únicos para runtime local e provedores online.
4. Criar Connectivity Manager e fallback entre provedores.
5. Implementar atualização segura de modelos/componentes.
6. Implementar atualização do APK via fluxo Android.
7. Refazer a interface em torno do estado real dos módulos.
8. Automatizar testes e publicar APK somente após build e validação.

Este documento é a especificação de trabalho. Um item só deve ser marcado como concluído após implementação e teste verificável.
