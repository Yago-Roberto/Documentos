# Documentos

App Android nativo, em Kotlin com Jetpack Compose, para ler, anotar e converter documentos no próprio aparelho,
com visual inspirado na One UI e cores dinâmicas do sistema. Não pede acesso à internet: nenhum arquivo sai do celular.

![Cinco telas do app: recentes, leitor com texto selecionado, ferramentas no modo escuro, conversão para PDF e leitor no modo escuro](imagens/telas.webp)

O motor de documentos é o [MuPDF](https://mupdf.com) (Artifex), sob a AGPL-3.0. O que isso muda para quem distribui o
app está em [Licença](#licença).

Projeto independente, sem vínculo com a Samsung. One UI é marca da Samsung Electronics.

## O que faz

- **Início:** recentes agrupados por data, categorias, filtros e pesquisa. Abre arquivos pelo seletor do sistema, pelo
  "Abrir com" e pelo "Compartilhar" de outros apps.
- **Leitor:** rolagem contínua, zoom com pinça e toque duplo, pesquisa sem diferenciar maiúsculas nem acentos, sumário,
  ir para página, modo noturno, senha de PDF protegido. Segurar uma palavra seleciona o texto, para copiar, marcar,
  pesquisar ou compartilhar; a cópia sai em parágrafos, sem as quebras de linha da folha.
- **Ler como texto:** o documento em texto corrido, na largura da tela, com a letra do tamanho que você quiser. As vozes do
  Android leem em voz alta, só com as que funcionam sem internet.
- **Formatos:** PDF, EPUB, MOBI, FB2, XPS, CBZ, imagens, texto, Markdown, CSV e código; Word, Excel, PowerPoint e
  OpenDocument com o motor do LibreOffice; desenhos DWG e DXF com a LibreDWG.
- **Edição de PDF:** marca-texto, sublinhado, riscado e notas sobre o texto, nota solta na página, caneta, caixa de texto, excluir anotação, desfazer, assinatura desenhada
  ou importada de uma imagem (com o papel apagado), que se arrasta até o lugar, e formulários (texto, caixas, opções e
  listas). Salva por cima do original quando o app tem permissão de escrita, ou como cópia.
- **Ferramentas:** juntar, dividir (extrair páginas ou separar todas), organizar páginas (arrastar, girar,
  duplicar, excluir, pôr folha em branco e inserir de outro arquivo), marca-d'água de texto ou imagem, cabeçalho, rodapé e
  número das páginas, comprimir sem perda, juntar fotos em PDF (inclusive HEIC), assinar e preencher formulários.
- **Comparar versões:** mostra as palavras, os desenhos e os tamanhos de página que mudaram entre dois arquivos e faz um PDF
  com cada mudança marcada. Onde o texto passou de uma página para outra, os desenhos não são comparados.
- **Medir em escala:** distância, perímetro e área sobre uma planta em PDF, presos às linhas do desenho. A escala é digitada
  ou tirada de uma medida conhecida, e cada medida fica no PDF como uma cota comum.
- **Renomear em lote:** troca o nome de vários arquivos, ou de uma pasta inteira, com prefixo, sufixo, numeração, texto
  ou expressão regular, data e dados do próprio arquivo, e separa em subpastas. Mostra a prévia antes, nunca põe um
  arquivo por cima de outro e desfaz.
- **Proteção:** pôr senha num PDF (AES de 256 bits), fazer uma cópia sem ela e tarjar trechos. A tarja apaga o texto, os
  desenhos e os pontos de imagem que ficam embaixo, e também os comentários, os campos e as propriedades do documento que
  poderiam guardar uma cópia. O original nunca é alterado: o resultado é sempre um arquivo novo. A limpeza de
  dados ocultos tira autor, datas, comentários, anexos, scripts e os dados da câmera das fotos em JPEG.
- **Impressão:** pelo serviço de impressão do Android, com as anotações.
- **Tela grande:** em tablets e dobráveis abertos, tira de miniaturas ao lado do documento, duas páginas lado a lado,
  listas em duas colunas e o ponto da leitura mantido ao dobrar, abrir ou girar. Meio aberto como livro, cada página fica
  de um lado da dobra; apoiado na mesa, a câmera mostra a folha em cima e os botões embaixo.
- **Várias janelas:** abre dois documentos lado a lado, recebe arquivos arrastados de outros apps e deixa arrastar para
  eles o texto selecionado.
- **Teclado, mouse e caneta:** Ctrl com C, A, F, G, S, Z, Y, + e -, Page Up e Page Down, Esc, Ctrl com a roda para o zoom,
  arrastar para selecionar, dois cliques para a palavra e três para o parágrafo. Com a caneta do aparelho em uso, o dedo
  só rola a página.

## Conversor

Escolha um ou vários arquivos, veja os formatos possíveis com a prévia do próprio arquivo e toque para converter.
Também dá para chegar nele pelo menu do leitor, pela seleção em Recentes e pelo "Compartilhar" de outros apps.

| De | Para |
|---|---|
| PDF, XPS | Word, Excel, CSV, JPEG, PNG, WebP, SVG, texto, Markdown, HTML, EPUB, ODT, RTF |
| Word, ODT, RTF e outros textos | PDF, Word, ODT, RTF, Markdown, HTML, EPUB, texto, imagens, tabelas para Excel |
| Excel, ODS, CSV, JSON | entre si, PDF, HTML, Word, Markdown |
| PowerPoint, ODP | PDF, imagens e entre si |
| Markdown, HTML, texto | PDF, Word, EPUB, ODT, RTF e entre si |
| EPUB, MOBI, FB2, CBZ | PDF, Word, EPUB, HTML, Markdown, texto, imagens |
| JPEG, PNG, WebP, GIF, BMP, HEIC, AVIF, TIFF | entre JPEG, PNG e WebP, PDF, Word |
| DWG, DXF e desenhos | PDF, DXF (de DWG), PNG, JPEG, SVG, ODG |
| SRT, VTT | entre si, texto, PDF, Word |

O PDF não guarda parágrafos nem tabelas: o app os reconstrói pela posição e pelo tamanho das letras.

## Scanner

O botão da câmera em Recentes, **Escanear** em Ferramentas ou o atalho de segurar o ícone do app abrem a câmera.

- **Captura:** contorno da folha ao vivo e foto automática quando ela está parada, ou pelo botão. Flash automático ou
  luz contínua. A foto sai na resolução cheia da câmera, não do vídeo. Também aceita fotos da galeria.
- **Ajuste automático:** recorta, endireita e corrige a perspectiva. Os cantos podem ser arrastados com uma lupa.
- **Páginas:** adicionar, ordenar arrastando, girar, refazer e excluir. A digitalização fica guardada até ser salva.
- **Filtros:** Automático (tira a sombra e clareia o papel), Original, Cinza e Preto e branco, com brilho e contraste.
- **Saída:** PDF, com texto pesquisável se quiser, ou JPEG. Salva ou compartilha.

O detector da folha e os filtros são Kotlin puro, em `scan/`, e têm testes que rodam sem aparelho.

## Widgets

- **Arquivos fixados** (2x2 a 4x4): lista ou miniaturas, com um + que fixa outro arquivo. Em Recentes, segure um arquivo
  e toque em **Fixar**; até 20.
- **Scanner** (1x1, 2x1 e 2x2): abre direto na câmera; o 2x2 também abre a galeria.
- **Ferramentas rápidas** (2x1 a 4x2): até oito atalhos, com as ferramentas e a ordem que você escolher.

Cores e opacidade se mudam segurando o widget e tocando em configurar. Na One UI 7 ou mais nova, o fundo fica desfocado.
Os ícones da interface e dos widgets saem de `scripts/icones.py`; `scripts/icone_frente.svg` é o desenho do ícone do app.

## Privacidade

O app não tem permissão de internet. O ONNX Runtime traz telemetria da Microsoft ligada por padrão e pede acesso à rede
no manifesto dele; aqui as permissões e o componente que a inicia são retirados e `ORT_DISABLE_TELEMETRY` é definida
antes de a biblioteca carregar. `PermissoesTest` confere isso.

## Reconhecimento de texto (OCR)

Fotos e páginas digitalizadas viram texto no conversor, e a ferramenta **Reconhecer texto** (também no menu do leitor)
põe o texto invisível sobre a digitalização, para pesquisar, marcar e copiar. Usa os modelos PP-OCRv6 no ONNX Runtime, sem
internet, e endireita folhas tortas, deitadas ou de ponta-cabeça. `scripts/ocr.sh` baixa os modelos antes de compilar.

## Estrutura

- `app/src/main/java/com/docs/yrrc/doc/`: acesso ao MuPDF numa única thread (`Mu.kt`) e as operações de PDF
  (`Ferramentas.kt`).
- `conv/`: núcleo do conversor em Kotlin puro (leitura e escrita de DOCX, HTML, EPUB, Markdown, XLSX, CSV, JSON e
  reconstrução de páginas de PDF), com testes que rodam sem aparelho: `./gradlew :app:testDebugUnitTest`.
  `doc/Conversor.kt` escolhe o motor de cada conversão.
- `scan/`: scanner (achar a folha, hora da foto automática, filtros e páginas); as telas ficam em `ui/scanner/`.
- `data/`: tipos de arquivo, cópia local para o MuPDF, lista de recentes com DataStore e as regras do renomeador
  (`Renomear.kt`, Kotlin puro).
- `ui/`: telas em Compose (início, leitor, leitor de texto, ferramentas) e os ícones.

## Compilar

Precisa do JDK 21, do SDK do Android e do NDK, com `ANDROID_HOME` e `ANDROID_NDK_HOME` definidas. Os motores não ficam
no repositório: os scripts os baixam e conferem o SHA-256 de cada um.

```sh
./scripts/libreoffice.sh   # motor do LibreOffice, compilado pelo F-Droid
./scripts/libredwg.sh      # compila a LibreDWG com o NDK
./scripts/ocr.sh           # modelos do reconhecimento de texto
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

O GitHub Actions faz o mesmo a cada envio para o `main` e roda os testes no emulador, sem publicar o APK. Ao publicar uma
versão na aba Releases, ele monta o APK assinado e o anexa a ela. A chave vem dos secrets `ASSINATURA_BASE64`,
`ASSINATURA_SENHA`, `ASSINATURA_ALIAS` e, se for diferente da senha do arquivo, `ASSINATURA_SENHA_CHAVE`.

## Licença

Copyright (C) 2026 Yago Roberto Reis Costa. O código deste repositório está sob a GNU GPL versão 3 ou posterior
(GPL-3.0-or-later); ver [`LICENSE`](LICENSE).

O APK inclui o MuPDF, que é AGPL-3.0. A seção 13 da GPL-3.0 permite essa combinação, e cada parte mantém a sua licença.
Na prática, quem distribui o APK, modificado ou não, precisa seguir também a AGPL-3.0 e oferecer o código-fonte completo;
quem deixa outras pessoas usarem pela rede uma versão modificada precisa oferecer o código a elas também.

Componentes de terceiros e as licenças deles em [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
