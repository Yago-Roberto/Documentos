# Documentos para Windows: desenho

Situação: aguardando aprovação.

## Intenção

Levar o Documentos para o PC com Windows, como leitor, editor, conversor e caixa de ferramentas para PDF e para os
arquivos que o Microsoft Office e o AutoCAD não abrem. Quem usa já tem o Office completo e o AutoCAD instalados, então o
app não repete o que eles fazem.

## Objetivos

- Abrir, ler, anotar, preencher, assinar, proteger e imprimir PDF.
- Abrir livros, quadrinhos, XPS, imagens, texto, Markdown, HTML, CSV, JSON e legendas.
- Converter esses formatos entre si e tirar de um PDF um Word ou um Excel editável.
- Oferecer as ferramentas de PDF e o renomear em lote que já existem no Android.
- Funcionar sem internet.

## Fora do escopo

- Scanner, câmera e widgets.
- Abrir ou converter arquivos do Office (DOC, DOCX, XLS, XLSX, PPT, PPTX, RTF, OpenDocument). Gravar DOCX e XLSX continua.
- DWG, DXF e outros desenhos que hoje passam pelo LibreOffice (ODG, VSD, PUB, CDR).
- LibreOffice e LibreDWG, que não entram no instalador.
- Alterar o texto que já existe dentro de um PDF. O app do Android também não faz isso.
- Atualização automática, loja da Microsoft e versões para Mac ou Linux.

## O que seria um fracasso

- O app do Android mudar de comportamento ou perder função por causa da reorganização.
- Perder ou estragar um arquivo original.
- Enviar qualquer arquivo ou dado pela rede.
- Ficar com cara de app de celular esticado.

## Caminhos considerados

1. **Mesmo código, com telas próprias para PC (escolhido).** Kotlin com Compose Desktop no mesmo repositório. Aproveita o
   conversor e as regras das ferramentas, e uma correção na parte comum vale para os dois apps. Exige reorganizar o
   projeto Android sem mudar o que ele faz.
2. **App novo em C# com WinUI.** Seria mais nativo, mas reescreve tudo e duplica cada correção.
3. **App Android num emulador.** Menos mudanças no código, mas é pesado e se integra mal com os arquivos do PC.

A proposta do caminho 1 foi feita na conversa. A resposta mudou o escopo do Office e do DWG e não fez objeção ao caminho;
a aprovação deste documento confirma a escolha.

## Como a pessoa usa

```
+--------------------------------------------------------------------------+
| Documentos    [ Contrato.pdf  x ] [ Livro.epub  x ]  [+]                  |
+-------------+------------------------------------------------------------+
| Recentes    | Marca-texto  Caneta  Texto  Assinar  Tarjar | Buscar  100%  |
| Ferramentas +---------+--------------------------------------------------+
| Conversor   | [ p. 1 ]|                                                  |
|             | [ p. 2 ]|              página do documento                 |
|             | [ p. 3 ]|                                                  |
|             | [ p. 4 ]|                                                  |
| Sobre       |         |                                    página 2 de 14|
+-------------+---------+--------------------------------------------------+
```

### Janela
- Menu lateral recolhível: Recentes, Ferramentas, Conversor e Sobre.
- Cada documento abre numa aba. Abrir um arquivo que já está aberto leva à aba dele.
- Soltar um arquivo em Recentes ou no leitor abre; soltar no Conversor adiciona à lista; soltar numa ferramenta usa nela.
- Só existe uma janela do app. "Abrir com" no Explorador cria uma aba nela.
- Tema claro ou escuro conforme o Windows, com cores fixas do app (o Windows não tem as cores dinâmicas do Android).

### Leitor
- PDF, XPS, EPUB, MOBI, FB2, CBZ, CBT e imagens no leitor de páginas; texto, Markdown, CSV, JSON, HTML, legendas e código no
  leitor de texto, como no Android.
- Miniaturas, sumário, busca, ir para página, duas páginas, modo noturno, senha e zoom com Ctrl e a roda.
- Mantém os atalhos atuais (Ctrl com C, A, F, G, S, Z, Y, + e -, Page Up, Page Down, Esc) e acrescenta Ctrl+O para abrir,
  Ctrl+P para imprimir, Ctrl+W para fechar a aba e Ctrl+Tab para trocar de aba.
- Arrastar seleciona texto, dois cliques pegam a palavra e três o parágrafo.
- Um arquivo do Office, DWG ou DXF aberto aqui mostra um aviso com o botão "Abrir no programa padrão".

### Editor de PDF
- Marca-texto, caneta, caixa de texto, apagar anotação, desfazer e refazer.
- Assinatura desenhada ou importada de imagem, com o fundo apagado, que se arrasta até o lugar.
- Formulários: texto, caixas, opções e listas.
- Tarja, que apaga de verdade o que fica embaixo.

### Ferramentas
Juntar, dividir, organizar páginas, comprimir, fotos em PDF, reconhecer texto (OCR), assinar, preencher formulário, pôr e
tirar senha, tarjar e renomear em lote.

### Conversor

| De | Para |
|---|---|
| PDF, XPS | Word, Excel, CSV, JPEG, PNG, WebP, SVG, texto, Markdown, HTML, EPUB; e PDF, quando a origem é XPS |
| EPUB, MOBI, FB2, CBZ, CBT | PDF, Word, EPUB, HTML, Markdown, texto, JPEG, PNG |
| Markdown, HTML, texto | PDF, Word, EPUB e entre si |
| CSV, TSV, JSON | Excel, PDF, HTML, Word, Markdown e entre si |
| JPEG, PNG, WebP, GIF, BMP, TIFF, SVG, HEIC, AVIF | PDF, JPEG, PNG, WebP, Word, Excel, texto, Markdown |
| SRT, VTT | entre si, texto, PDF, Word |

ODT, RTF e ODS saem da lista de destinos porque dependem do LibreOffice; o Word e o Excel salvam nesses formatos.

## Regras que não podem quebrar

- Salvar por cima do original só com "Salvar" ou Ctrl+S. A gravação vai primeiro para um arquivo temporário na mesma pasta,
  que substitui o original só depois de completo.
- Tarja, senha, ferramentas e conversor geram sempre um arquivo novo e nunca põem um arquivo por cima de outro.
- Fechar uma aba ou a janela com mudanças pergunta: Salvar, Descartar ou Cancelar.
- Se outro programa está usando o arquivo ou a pasta não aceita gravação, o app avisa e oferece "Salvar como".
- Se o arquivo mudou no disco depois de aberto, o app pergunta antes de salvar por cima.
- Nenhuma parte do app usa a rede. A telemetria do ONNX Runtime fica desligada, como no Android.
- Erro num arquivo de um lote não para os outros; no fim aparece o que falhou e por quê.

## Como é feito

### Partes do projeto
- `nucleo/`: Kotlin para JVM, sem Android. Recebe `conv/`, as regras do renomear, a seleção, o núcleo do OCR e, no que
  der, as operações de PDF.
- `app/`: o app Android, que passa a usar o `nucleo`.
- `desktop/`: o app Windows, em Compose Desktop, com telas próprias.

As partes que dependem de imagem, arquivo ou cache do Android ficam atrás de interfaces pequenas no `nucleo`, com uma
implementação para cada app. O código do scanner e dos widgets continua só no `app/`.

### Motores
- **PDF, livros, XPS e quadrinhos:** MuPDF 1.28.5, a versão usada no Android, compilado para Windows de 64 bits pelo projeto oficial
  `platform/win32/javaviewerlib.vcxproj`. As páginas são desenhadas em `Pixmap`, porque `AndroidDrawDevice` não existe no PC.
- **OCR:** `com.microsoft.onnxruntime:onnxruntime` 1.32.0, com os modelos que `scripts/ocr.sh` já baixa.
- **Texto, Markdown, HTML, CSV, JSON e legendas para PDF:** hoje passam por DOCX e LibreOffice. No PC, o `nucleo` grava HTML
  e o MuPDF o diagrama e grava o PDF. Tabela com mais de seis colunas usa a folha deitada. O resultado não será idêntico
  ao do Android.
- **HEIC e AVIF:** pelos decodificadores do Windows, que podem exigir extensões da Microsoft Store. Sem elas, o app diz
  qual falta.
- **Impressão:** diálogo de impressão do Windows, com as páginas e as anotações desenhadas pelo MuPDF.
- **Dados do app:** recentes e preferências em `%APPDATA%\Documentos`; temporários em `%LOCALAPPDATA%\Documentos`, limpos ao
  abrir.

### Instalador
- Um `.msi` para Windows 10 e 11 de 64 bits, com o Java incluído. Instala só para o usuário, sem pedir administrador.
- Aparece no "Abrir com" dos formatos que lê, sem se tornar o programa padrão por conta própria.
- Sem certificado de assinatura, o Windows mostra o aviso do SmartScreen na primeira instalação.
- Inclui as licenças dos componentes e o endereço do código-fonte, como pede a AGPL do MuPDF.

## Etapas

1. **Prova dos motores no Windows.** Abrir, desenhar, anotar e salvar um PDF pelo MuPDF; reconhecer uma página com o OCR;
   gerar um PDF a partir de HTML com tabela; abrir uma foto HEIC. Se o MuPDF falhar, o trabalho para e o desenho é revisto.
2. **Separar o `nucleo`.** O Android continua igual, com os testes atuais passando.
3. **Leitor e editor.**
4. **Ferramentas e conversor.**
5. **Instalador.**

## Como saber que está certo

- Os testes de unidade do Android continuam passando, e os do conversor passam a rodar também no `nucleo`.
- O GitHub Actions ganha uma tarefa em Windows que compila o MuPDF, roda os testes do desktop e gera o instalador. A tarefa
  atual do Android, com os testes no emulador, continua.
- Testes novos para: gravação segura, arquivo bloqueado por outro programa, nomes repetidos, tarja sem texto recuperável,
  senha e cada linha da tabela do conversor.
- Quem usa instala no próprio PC e confere leitura, anotação, impressão e uma conversão para Word.

## Riscos

- Nenhum motor foi testado no Windows até agora.
- A diagramação de tabelas em HTML pelo MuPDF pode ficar pobre. A alternativa é usar o Word instalado para gerar o PDF.
- HEIC e AVIF dependem de componentes do Windows que podem não estar instalados.

## Decisões de quem escreveu, para conferir

- PDF para Word e Excel continua, mesmo sem o motor do Office, porque é código próprio.
- Arquivos do Office não entram no conversor; "Salvar como PDF" fica com o próprio Office.
- Uma janela com abas, em vez de uma janela por documento.
- Instalação por usuário e só para 64 bits.
- Pontos que ficam para quem constrói: nomes das classes, bibliotecas pequenas e detalhes visuais das telas.
