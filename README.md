# AURION — reconstrução limpa

Aplicativo Android nativo, Kotlin + Jetpack Compose. Este repositório foi substituído por uma base nova, sem copiar os arquivos do aplicativo anterior.

## Estado real desta primeira entrega
- Aplicativo Android instalável em princípio, com pipeline GitHub Actions para compilar o APK.
- Banco SQLite local para persistir mensagens e recuperar registros por palavra-chave.
- Interface de conversa mínima e indicador de quantidade de registros.
- Sem chamadas de rede ou chave de API obrigatória.

## Limitações explícitas
Este primeiro núcleo **ainda não é um modelo de IA generativa**. A resposta atual é determinística. Não há ainda inferência GGUF/llama.cpp, reconhecimento/síntese de voz, agente autônomo ou atualização automática. Esses recursos exigem integração e testes próprios; não são simulados nesta versão.

## Build
O workflow `.github/workflows/android.yml` compila `:app:assembleDebug` e publica o APK como artefato da execução do GitHub Actions.
