# Ludo — estrutura pública para revisão

Esta pasta foi publicada para outra IA (ou qualquer pessoa) visualizar e revisar a estrutura do app **Ludo** (assistente pessoal Android da OPPA, versão 0.4.0).

Comece pelo [ESTRUTURA.md](ESTRUTURA.md): ele traz a árvore de arquivos, a arquitetura, o fluxo de voz, o histórico de problemas no aparelho e perguntas objetivas para revisão.

## O que está aqui

Somente arquivos de texto UTF-8: código Android (`MainActivity.java`, `AndroidManifest.xml`, recursos XML), script de compilação manual (`android/build-views.sh`), backend FastAPI em Python e os relatórios em Markdown.

## O que foi omitido (e por quê)

- **Imagens binárias** (personagem ETzinho `ludo_personagem.webp`, ícones `ic_launcher*.png`): o método de publicação usado só aceita arquivos de texto UTF-8. Os caminhos e tamanhos estão listados no ESTRUTURA.md.
- **APK compilado**: não está neste repositório.
- **Modelo de voz Vosk** (`vosk-model-small-pt-0.3`, ~41 MB no APK) e as bibliotecas Vosk/JNA (AAR): não estão neste repositório; versões e onde baixar estão no ESTRUTURA.md.
- **Segredos**: nenhuma chave de API, senha, keystore de assinatura ou arquivo `.env` foi publicado. No `build-views.sh`, a senha da keystore aparece apenas como `<SENHA_DA_SUA_KEYSTORE>`.

## Problema principal em aberto

O comando de voz abre a janela separada do Google (`RecognizerIntent`), em vez de ser capturado dentro do próprio Ludo. A ativação falando "Ludo" usa Vosk offline contínuo. Detalhes e perguntas de revisão no ESTRUTURA.md.

## 0.8.0 — Ludo 3D
O modelo `ludo.glb` (6,2 MB) e o `model-viewer.min.js` (935 KB) são
binários/grandes e não estão neste repositório (push só aceita texto);
o `index.html` do palco 3D está em
`android/app/src/main/assets/ludo3d/index.html`. O GLB vai nos assets do
APK e é renderizado offline em WebView, com fallback para a imagem 2D.
