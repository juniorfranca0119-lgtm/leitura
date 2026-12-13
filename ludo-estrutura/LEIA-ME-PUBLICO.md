# Ludo — estrutura pública para leitura por IA

Esta pasta foi publicada para a IA do Senhor Jun (ou qualquer pessoa)
**ler e revisar a estrutura completa** do app **Ludo**, assistente pessoal
Android da OPPA, na versão **0.8.4** (versionCode 25).

## Por onde começar

1. **[ESTRUTURA.md](ESTRUTURA.md)** — documento principal, feito para
   leitura por IA: visão geral, árvore de arquivos com tamanhos/linhas,
   arquitetura (3D, voz, cérebro Gemini, roteador de intenções, autonomia
   por acessibilidade, Wallet demonstração), layout das abas, fluxos passo
   a passo, permissões, dependências e onde baixar, como compilar,
   histórico de problemas, pendências e 10 perguntas objetivas de revisão.
   - Leitura direta (raw):
     https://raw.githubusercontent.com/juniorfranca0119-lgtm/leitura/main/ludo-estrutura/ESTRUTURA.md
2. **Código-fonte** nesta pasta: `MainActivity.java`,
   `LudoAcessibilidadeService.java`, `AndroidManifest.xml`,
   `assets/ludo3d/index.html`, `android/build-views.sh` e `backend/`
   (FastAPI, reserva opcional).
3. **RELATORIO.md** — histórico detalhado de cada versão e teste.

## O que está aqui

Somente arquivos de texto UTF-8: código Android (Java, XML, HTML/JS do
palco 3D), script de compilação manual, backend Python e relatórios em
Markdown.

## O que foi omitido (e por quê)

O método de publicação aceita apenas texto UTF-8, então ficaram de fora os
binários — todos listados com tamanho e papel no ESTRUTURA.md:

- **APK compilado** `ludo.apk` (46.816.487 bytes, SHA-256 no ESTRUTURA.md).
- **Modelo 3D** `ludo.glb` (~6,0 MB, 12 animações) e
  `model-viewer.min.js` (~914 KB).
- **Modelo de voz Vosk** `vosk-model-small-pt-0.3` e bibliotecas Vosk/JNA
  (AAR + `.so`): versões e onde baixar estão no ESTRUTURA.md.
- **Imagens** do personagem 2D e ícones do app.
- **Segredos:** nenhuma chave de API, senha, keystore de assinatura ou
  arquivo `.env`. No `build-views.sh`, a senha aparece apenas como
  `<SENHA_DA_SUA_KEYSTORE>`; a chave do Gemini fica só no aparelho do
  usuário, no campo próprio da aba Perfil.

## Estado atual em uma frase

O Ludo 0.8.4 abre com o personagem 3D animado de frente, responde por voz
e texto com cérebro Gemini, ativa falando "Ludo!" via Vosk offline, executa
ações por roteador de intenções e autonomia supervisionada; as pendências
são o teste completo do e-mail autônomo no aparelho, o bloqueio do Play
Protect na instalação manual e a Wallet real (hoje demonstração).
