#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Yago Roberto Reis Costa
"""Gera os ícones da interface: desenho próprio, no estilo de linhas finas e cantos redondos da One UI.

Cada ícone é descrito por traços numa grade de 24x24, todos com a mesma espessura e pontas redondas
(o mesmo traço dos ícones da Calculadora Financeira e do Música).
Saídas:
  app/src/main/java/<pacote>/ui/common/Desenhos.kt   ícones do app (Compose)
  app/src/main/res/drawable/widget_ic_*.xml          ícones dos widgets (vetores do Android, em branco)
  app/src/main/res/drawable/ic_camera.xml            câmera do atalho Escanear (em azul)
  --previa PASTA                                     SVG de cada ícone e prévias claro/escuro

Uso: python3 scripts/icones.py [--previa PASTA]   (a prévia precisa do cairosvg)
"""
import argparse
import math
import pathlib

TRACO = 1.6  # espessura das linhas, na grade de 24
BORDA = 1.6  # contorno das formas cheias, que arredonda os cantos delas


# Tipos de parte: "t" linha, "c" forma cheia, "cb" forma cheia com os cantos arredondados pelo contorno
def _n(v):
    return f"{v:.3f}".rstrip("0").rstrip(".")


def circulo(cx, cy, r):
    return f"M{_n(cx - r)},{_n(cy)} A{_n(r)},{_n(r)} 0 1 0 {_n(cx + r)},{_n(cy)} A{_n(r)},{_n(r)} 0 1 0 {_n(cx - r)},{_n(cy)} Z"


def ret(x, y, w, h, r):
    return (f"M{_n(x + r)},{_n(y)} H{_n(x + w - r)} A{_n(r)},{_n(r)} 0 0 1 {_n(x + w)},{_n(y + r)} V{_n(y + h - r)} "
            f"A{_n(r)},{_n(r)} 0 0 1 {_n(x + w - r)},{_n(y + h)} H{_n(x + r)} A{_n(r)},{_n(r)} 0 0 1 {_n(x)},{_n(y + h - r)} "
            f"V{_n(y + r)} A{_n(r)},{_n(r)} 0 0 1 {_n(x + r)},{_n(y)} Z")


def ponta(x, y, graus, lado=3.4, abertura=45):
    """Ponta de seta em (x, y), apontando para o ângulo dado (0 = direita, 90 = baixo)."""
    pts = []
    for s in (-1, 1):
        a = math.radians(graus + 180 + s * abertura)
        pts.append((x + lado * math.cos(a), y + lado * math.sin(a)))
    (x1, y1), (x2, y2) = pts
    return f"M{_n(x1)},{_n(y1)} L{_n(x)},{_n(y)} L{_n(x2)},{_n(y2)}", "t"


def linhas(x0, x1, ys):
    return [(f"M{_n(x0)},{_n(y)} H{_n(x1)}", "t") for y in ys]


def folha(x=5.25, y=3.75, w=13.5, h=16.5, dobra=4.5):
    """Página com a ponta de cima dobrada."""
    r, x1, y1 = 2.25, x + w, y + h
    contorno = (f"M{_n(x + r)},{_n(y)} H{_n(x1 - dobra)} L{_n(x1)},{_n(y + dobra)} V{_n(y1 - r)} "
                f"A{_n(r)},{_n(r)} 0 0 1 {_n(x1 - r)},{_n(y1)} H{_n(x + r)} A{_n(r)},{_n(r)} 0 0 1 {_n(x)},{_n(y1 - r)} "
                f"V{_n(y + r)} A{_n(r)},{_n(r)} 0 0 1 {_n(x + r)},{_n(y)} Z")
    vinco = f"M{_n(x1 - dobra)},{_n(y)} V{_n(y + dobra - 1.25)} A1.25,1.25 0 0 0 {_n(x1 - dobra + 1.25)},{_n(y + dobra)} H{_n(x1)}"
    return [(contorno, "t"), (vinco, "t")]


def cantos(a=4.5, b=19.5, braco=3.75, r=1.75):
    """Os quatro cantos de um visor, como no enquadramento do scanner."""
    return [
        (f"M{_n(a)},{_n(a + braco)} V{_n(a + r)} A{_n(r)},{_n(r)} 0 0 1 {_n(a + r)},{_n(a)} H{_n(a + braco)}", "t"),
        (f"M{_n(b - braco)},{_n(a)} H{_n(b - r)} A{_n(r)},{_n(r)} 0 0 1 {_n(b)},{_n(a + r)} V{_n(a + braco)}", "t"),
        (f"M{_n(b)},{_n(b - braco)} V{_n(b - r)} A{_n(r)},{_n(r)} 0 0 1 {_n(b - r)},{_n(b)} H{_n(b - braco)}", "t"),
        (f"M{_n(a + braco)},{_n(b)} H{_n(a + r)} A{_n(r)},{_n(r)} 0 0 1 {_n(a)},{_n(b - r)} V{_n(b - braco)}", "t"),
    ]


def chave(x, lado):
    """Chave de JSON com a haste em x; lado 1 abre, -1 fecha."""
    m, b = x + 2.25 * lado, x
    return (f"M{_n(m)},4.75 C{_n(b + 0.5 * lado)},4.75 {_n(b)},5.5 {_n(b)},7.25 V9.75 C{_n(b)},11.25 {_n(b - 0.75 * lado)},12 "
            f"{_n(b - 2 * lado)},12 C{_n(b - 0.75 * lado)},12 {_n(b)},12.75 {_n(b)},14.25 V16.75 C{_n(b)},18.5 {_n(b + 0.5 * lado)},19.25 "
            f"{_n(m)},19.25"), "t"


def alfinete(cortado):
    partes = [("M8.75,4.25 H15.25", "t"),
              ("M10,4.25 V9.25 L7.25,13.25 H16.75 L14,9.25 V4.25", "t"),
              ("M12,13.25 V19.75", "t")]
    return partes + ([("M4.75,4.75 L19.25,19.25", "t")] if cortado else [])


def giro():
    # arco no sentido horário que segue reto um pouco no fim, para a ponta da seta não encostar no arco
    r, fim, reto = 7.25, -80, 2.5
    x1, y1 = 12 + r * math.cos(math.radians(fim)), 12 + r * math.sin(math.radians(fim))
    rumo = math.radians(fim + 90)
    x2, y2 = x1 + reto * math.cos(rumo), y1 + reto * math.sin(rumo)
    return [(f"M19.25,12 A{_n(r)},{_n(r)} 0 1 1 {_n(x1)},{_n(y1)} L{_n(x2)},{_n(y2)}", "t"),
            ponta(x2, y2, fim + 90, 3.4)]


PAGINA = folha()
CANETA = "M15.2,4.9 L19.1,8.8 L9.1,18.8 L4.75,19.25 L5.2,14.9 Z"
BANDEJA = "M5,13.25 V17 A2.5,2.5 0 0 0 7.5,19.5 H16.5 A2.5,2.5 0 0 0 19,17 V13.25"

ICONES = {
    # Navegação e ações gerais
    "Search": [(circulo(10.75, 10.75, 6), "t"), ("M15.25,15.25 L19.5,19.5", "t")],
    "More": [(circulo(12, 6, 1.35), "c"), (circulo(12, 12, 1.35), "c"), (circulo(12, 18, 1.35), "c")],
    "Plus": [("M12,5.25 V18.75", "t"), ("M5.25,12 H18.75", "t")],
    "Clock": [(circulo(12, 12, 8.25), "t"), ("M12,7.75 V12 L14.9,13.75", "t")],
    "Tools": [(ret(4.5, 4.5, 6.25, 6.25, 1.75), "t"), (circulo(16.375, 7.625, 3.4), "t"),
              (ret(4.5, 13.25, 6.25, 6.25, 1.75), "t"), (ret(13.25, 13.25, 6.25, 6.25, 1.75), "t")],
    "Back": [("M19,12 H5.5", "t"), ("M11,6.25 L5.25,12 L11,17.75", "t")],
    "ArrowLeft": [("M18,12 H6.25", "t"), ponta(6.25, 12, 180, 4.4)],
    "ArrowRight": [("M6,12 H17.75", "t"), ponta(17.75, 12, 0, 4.4)],
    "ChevronRight": [("M9.5,6.5 L15,12 L9.5,17.5", "t")],
    "ChevronDown": [("M6.5,9.5 L12,15 L17.5,9.5", "t")],
    "ChevronUp": [("M6.5,14.5 L12,9 L17.5,14.5", "t")],
    "Close": [("M6.5,6.5 L17.5,17.5", "t"), ("M17.5,6.5 L6.5,17.5", "t")],
    "Check": [("M5.25,12.5 L9.75,17 L18.75,7.5", "t")],
    "Share": [(BANDEJA, "t"), ("M12,15 V4.5", "t"), ("M8,8.5 L12,4.5 L16,8.5", "t")],
    "Save": [(BANDEJA, "t"), ("M12,4.5 V15", "t"), ("M8,11 L12,15 L16,11", "t")],
    "Trash": [("M4.5,7 H19.5", "t"),
              ("M9.5,7 V5.5 A1.25,1.25 0 0 1 10.75,4.25 H13.25 A1.25,1.25 0 0 1 14.5,5.5 V7", "t"),
              ("M6.5,7 L7.3,17.6 A2.25,2.25 0 0 0 9.55,19.75 H14.45 A2.25,2.25 0 0 0 16.7,17.6 L17.5,7", "t"),
              ("M10.25,10.75 V16", "t"), ("M13.75,10.75 V16", "t")],
    "Undo": [("M5.25,9.5 H14.5 A4.75,4.75 0 0 1 14.5,19 H9.5", "t"), ponta(5.25, 9.5, 180, 3.9)],
    "Rotate": giro(),
    "Info": [(circulo(12, 12, 8.5), "t"), ("M12,11 V16.5", "t"), (circulo(12, 7.85, 1.05), "c")],
    "Mic": [(ret(9, 3.75, 6, 10.5, 3), "t"), ("M5.75,11.75 A6.25,6.25 0 0 0 18.25,11.75", "t"), ("M12,18 V20.25", "t")],
    "Remove": [(circulo(12, 12, 8.25), "t"), ("M8.25,12 H15.75", "t")],
    "Moon": [("M19.25,14.6 A7.75,7.75 0 1 1 9.4,4.75 A6.25,6.25 0 0 0 19.25,14.6 Z", "t")],
    "List": [(circulo(5.6, 7, 1.15), "c"), (circulo(5.6, 12, 1.15), "c"), (circulo(5.6, 17, 1.15), "c")]
            + linhas(9.25, 19, (7, 12)) + linhas(9.25, 15.5, (17,)),
    "Prender": alfinete(False),
    "Soltar": alfinete(True),
    "Convert": [("M5.5,8.5 H18.25", "t"), ponta(18.25, 8.5, 0, 3.6),
                ("M18.5,15.5 H5.75", "t"), ponta(5.75, 15.5, 180, 3.6)],
    # Ferramentas do leitor
    "Mark": [("M13.6,4.6 L19.4,10.4 L12.4,17.4 L6.6,11.6 Z", "t"), ("M6.6,11.6 L5.4,15.9 L8.1,18.6 L12.4,17.4", "t"),
             ("M14.75,19.75 H19.5", "t")],
    "Pen": [(CANETA, "t"), ("M13,7.1 L16.9,11", "t")],
    "Text": [("M5.75,6.25 H18.25", "t"), ("M12,6.25 V18.75", "t"), ("M9.5,18.75 H14.5", "t")],
    "Sign": [("M4.5,15.75 C6,12.25 7.4,8.25 9,8.75 C10.7,9.3 8.4,15.6 10.3,15.4 C11.6,15.25 12.1,12.4 13.4,12.4 "
              "C14.6,12.4 14.1,14.9 15.4,14.9 C16.4,14.9 17.2,13.6 19.5,13.35", "t"), ("M4.5,19.5 H19.5", "t")],
    "Pages": PAGINA,
    "ToPdf": PAGINA + [("M12,10.25 V16.5", "t"), ("M9.4,13.9 L12,16.5 L14.6,13.9", "t")],
    "Ocr": cantos() + linhas(8.5, 15.5, (10,)) + linhas(8.5, 13.25, (14,)),
    # Ferramentas de PDF
    "Merge": [("M7,4.75 V7.25 C7,10.25 12,10.5 12,13.75 V19", "t"), ("M17,4.75 V7.25 C17,10.25 12,10.5 12,13.75", "t"),
              ("M8.9,15.9 L12,19 L15.1,15.9", "t")],
    "Split": [("M12,4.75 V9.75 C12,13.25 7,13.5 7,16.5 V19.25", "t"), ("M12,9.75 C12,13.25 17,13.5 17,16.5 V19.25", "t"),
              ("M4.6,16.85 L7,19.25 L9.4,16.85", "t"), ("M14.6,16.85 L17,19.25 L19.4,16.85", "t")],
    "Reorder": [(ret(4.25, 4.5, 9, 6, 1.75), "t"), (ret(4.25, 13.5, 9, 6, 1.75), "t"), ("M17.5,5 V19", "t"),
                ("M15.1,7.4 L17.5,5 L19.9,7.4", "t"), ("M15.1,16.6 L17.5,19 L19.9,16.6", "t")],
    "Rename": [("M11,7.25 H6.5 A2.25,2.25 0 0 0 4.25,9.5 V14.5 A2.25,2.25 0 0 0 6.5,16.75 H11", "t"),
               ("M18,7.25 A2.25,2.25 0 0 1 19.75,9.5 V14.5 A2.25,2.25 0 0 1 18,16.75", "t"), ("M14.5,4.5 V19.5", "t"),
               ("M12.5,4.5 H16.5", "t"), ("M12.5,19.5 H16.5", "t")],
    "Pasta": [("M3.75,7.5 A2.25,2.25 0 0 1 6,5.25 H9.1 L11.35,7.5 H18 A2.25,2.25 0 0 1 20.25,9.75 V16.5 A2.25,2.25 0 0 1 18,18.75 "
               "H6 A2.25,2.25 0 0 1 3.75,16.5 Z", "t")],
    "Compress": [("M12,3.75 V9", "t"), ("M9,6 L12,9 L15,6", "t"), ("M12,20.25 V15", "t"), ("M9,18 L12,15 L15,18", "t"),
                 ("M5,12 H19", "t")],
    "Image": [(ret(3.75, 4.75, 16.5, 14.5, 2.75), "t"), (circulo(9, 9.75, 1.6), "t"),
              ("M4.25,17.25 L9,13 L12.25,15.75 L15.25,12.75 L19.75,17", "t")],
    "Copy": [(ret(8.5, 8.5, 11, 11, 2.5), "t"), ("M15.5,5.5 A1,1 0 0 0 14.5,4.5 H7 A2.5,2.5 0 0 0 4.5,7 V14.5 A1,1 0 0 0 5.5,15.5", "t")],
    "SelectAll": cantos() + [(ret(8.25, 8.25, 7.5, 7.5, 1.5), "cb")],
    "Lock": [(ret(5.25, 10.5, 13.5, 9.25, 2.5), "t"), ("M8.25,10.5 V8 A3.75,3.75 0 0 1 15.75,8 V10.5", "t"), ("M12,14 V16.25", "t")],
    "Redact": [("M4.75,6.5 H19.25", "t"), (ret(4.75, 10, 14.5, 4, 1), "cb"), ("M4.75,17.5 H13", "t")],
    "Form": [(ret(4.75, 3.75, 14.5, 16.5, 2.5), "t"), ("M7.75,8.6 L9.15,10 L11.6,7.5", "t"), ("M13.5,8.75 H16.25", "t"),
             (ret(7.75, 12.75, 8.5, 3.25, 1), "t"), ("M7.75,18.25 H11.5", "t")],
    "Underline": [("M7.25,4.75 V11 A4.75,4.75 0 0 0 16.75,11 V4.75", "t"), ("M5.5,19.25 H18.5", "t")],
    "Strike": [("M16.75,7.5 A4,3 0 0 0 12.75,4.75 H11.25 A3.75,3.6 0 0 0 9,11.25", "t"),
               ("M7.25,16.5 A4,3 0 0 0 11.25,19.25 H12.75 A3.9,3.7 0 0 0 16.4,14.6", "t"), ("M4.5,12 H19.5", "t")],
    "Note": [("M7,4.5 H17 A2.5,2.5 0 0 1 19.5,7 V13.5 L13.5,19.5 H7 A2.5,2.5 0 0 1 4.5,17 V7 A2.5,2.5 0 0 1 7,4.5 Z", "t"),
             ("M19.5,13.5 H15.5 A2,2 0 0 0 13.5,15.5 V19.5", "t"), ("M8.25,9 H15.75", "t"), ("M8.25,12.5 H11.75", "t")],
    "Watermark": [("M12,4 C9,8 6.25,10.9 6.25,14.25 A5.75,5.75 0 0 0 17.75,14.25 C17.75,10.9 15,8 12,4 Z", "t"),
                  ("M9.4,14.5 A2.75,2.75 0 0 0 12,17", "t")],
    "Header": [(ret(5, 3.75, 14, 16.5, 2.5), "t"), ("M8.25,7.5 H12.5", "t"), ("M15,16.75 H15.75", "t"), ("M8.25,16.75 H11.5", "t")],
    "Clean": [("M19.25,4.75 L12.5,11.5", "t"), ("M9.6,9.4 L14.6,14.4 L10.75,19.5 C8,19.25 5,16.25 4.5,13.25 Z", "t"),
              ("M7.6,16.4 L9.9,14.1", "t")],
    "Blank": [(ret(5, 3.75, 14, 16.5, 2.5), "t"), ("M12,8.75 V15.25", "t"), ("M8.75,12 H15.25", "t")],
    "Insert": [(BANDEJA, "t"), ("M12,4.5 V14", "t"), ("M7.25,9.25 H16.75", "t")],
    "Compare": [("M9.75,5 H6.5 A2,2 0 0 0 4.5,7 V17 A2,2 0 0 0 6.5,19 H9.75", "t"), ("M14.25,5 H17.5 A2,2 0 0 1 19.5,7 V17 A2,2 0 0 1 17.5,19 H14.25", "t"),
                ("M12,3.5 V20.5", "t"), ("M7,9.5 H9", "t"), ("M15,9.5 H17", "t"), ("M15,13.5 H17", "t")],
    "Ruler": [("M15.6,3.9 L20.1,8.4 L8.4,20.1 L3.9,15.6 Z", "t"), ("M13,6.5 L15,8.5", "t"), ("M10.3,9.2 L12.8,11.7", "t"), ("M7.6,11.9 L9.6,13.9", "t")],
    "Play": [("M8.25,5.25 L18.5,12 L8.25,18.75 Z", "t")],
    "Pause": [("M8.75,5.75 V18.25", "t"), ("M15.25,5.75 V18.25", "t")],
    # Scanner
    "Camera": [("M3.25,9.25 A3,3 0 0 1 6.25,6.25 H8.25 L9.4,4.6 A1,1 0 0 1 10.2,4.25 H13.8 A1,1 0 0 1 14.6,4.6 L15.75,6.25 "
                "H17.75 A3,3 0 0 1 20.75,9.25 V16.25 A3,3 0 0 1 17.75,19.25 H6.25 A3,3 0 0 1 3.25,16.25 Z", "t"),
               (circulo(12, 12.75, 3.4), "t"), (circulo(17.2, 9.35, 0.95), "c")],
    "Bolt": [("M13.25,3.75 L6.5,13.25 H11.5 L10.75,20.25 L17.5,10.75 H12.5 Z", "t")],
    "Lamp": [("M7.5,3.75 H16.5 V5.75 L14.5,9.25 H9.5 L7.5,5.75 Z", "t"),
             ("M9.5,9.25 V18.5 A1.75,1.75 0 0 0 11.25,20.25 H12.75 A1.75,1.75 0 0 0 14.5,18.5 V9.25", "t"),
             ("M12,12.75 V14.75", "t")],
    "Crop": [("M7,3.75 V15.5 A1.5,1.5 0 0 0 8.5,17 H20.25", "t"), ("M3.75,7 H15.5 A1.5,1.5 0 0 1 17,8.5 V20.25", "t")],
    "Magic": [(circulo(12, 8.75, 4.5), "t"), (circulo(8.9, 14.25, 4.5), "t"), (circulo(15.1, 14.25, 4.5), "t")],
    "Auto": cantos() + [("M8.75,8.5 L15.6,9.1 L15.25,15.6 L8.4,15 Z", "t")],
    "Expand": [("M4.5,9 V4.5 H9", "t"), ("M15,4.5 H19.5 V9", "t"), ("M19.5,15 V19.5 H15", "t"), ("M9,19.5 H4.5 V15", "t"),
               ("M5,5 L9.5,9.5", "t"), ("M19,5 L14.5,9.5", "t"), ("M19,19 L14.5,14.5", "t"), ("M5,19 L9.5,14.5", "t")],
    # Formatos do conversor
    "Memo": PAGINA + linhas(8.5, 15.5, (12.25,)) + linhas(8.5, 13.25, (15.75,)),
    "Noticia": [(ret(4.25, 4.25, 15.5, 15.5, 2.5), "t"), (ret(7.5, 7.5, 4, 4, 1), "t")]
               + linhas(14, 16.5, (8.25, 10.75)) + linhas(7.5, 16.5, (14.5,)) + linhas(7.5, 13.5, (16.75,)),
    "Rico": [("M5.25,16.25 L9.75,5 L14.25,16.25", "t"), ("M7,12 H12.5", "t"), ("M19.5,12.75 V16.25", "t"),
             (circulo(17.75, 14.5, 1.75), "t"), ("M4.75,19.5 H19.25", "t")],
    "Lista": [("M10,4.75 L8.5,19.25", "t"), ("M15.75,4.75 L14.25,19.25", "t"), ("M5.25,9.25 H19", "t"),
              ("M4.75,14.75 H18.5", "t")],
    "Globo": [(circulo(12, 12, 8.25), "t"), ("M3.75,12 H20.25", "t"),
              ("M12,3.75 C9.25,6.4 9.25,17.6 12,20.25 C14.75,17.6 14.75,6.4 12,3.75 Z", "t")],
    "Livro": [("M12,6.6 C10.2,5.1 7.4,4.6 4.25,5 V18.25 C7.4,17.85 10.2,18.35 12,19.75 C13.8,18.35 16.6,17.85 19.75,18.25 "
               "V5 C16.6,4.6 13.8,5.1 12,6.6 Z", "t"), ("M12,6.6 V19.5", "t")],
    "Grade": [(ret(3.75, 4.75, 16.5, 14.5, 2.75), "t"), ("M3.75,9.6 H20.25", "t"), ("M3.75,14.4 H20.25", "t"),
              ("M9.25,9.6 V19.25", "t"), ("M14.75,9.6 V19.25", "t")],
    "Calculo": [(ret(5.25, 3.75, 13.5, 16.5, 2.75), "t"), ("M8.5,7.75 H15.5", "t")]
               + [(circulo(x, y, 1), "c") for y in (11.75, 15.75) for x in (8.9, 12, 15.1)],
    "Dados": [(f"M{_n(a)},{_n(y)} H{_n(b)}", "t") for y in (7, 12, 17) for a, b in ((4.75, 7.75), (10.5, 13.5), (16.25, 19.25))],
    "Colchetes": [chave(7.25, 1), chave(16.75, -1)],
    "Quadro": [(ret(3.25, 4.25, 17.5, 12, 2.5), "t"), ("M12,16.25 V19.75", "t"), ("M8.5,19.75 H15.5", "t"),
               ("M8.5,12.75 V11", "t"), ("M12,12.75 V7.75", "t"), ("M15.5,12.75 V9.5", "t")],
    "Slide": [(ret(3.25, 4.75, 17.5, 11.5, 2.5), "t"), ("M10.6,8.3 L14.4,10.5 L10.6,12.7 Z", "t"),
              (circulo(8.5, 19.25, 0.9), "c"), (circulo(12, 19.25, 0.9), "c"), (circulo(15.5, 19.25, 0.9), "c")],
    "Foto": [(ret(4.25, 4.25, 15.5, 15.5, 3), "t"), ("M4.75,16.5 L9.25,12 L13.5,16.25", "t"),
             ("M11.75,14.5 L14.25,12 L19.25,17", "t"), (circulo(15.25, 8.75, 1.5), "c")],
    "Fotos": [(ret(3.75, 7.25, 12.5, 13, 2.5), "t"), ("M8,3.75 H16.75 A3,3 0 0 1 19.75,6.75 V16.5", "t"),
              (circulo(7.9, 11.4, 1.2), "t"), ("M3.95,18 L6.9,15.6 L9,17.2 L12.4,13.6 L16.1,17", "t")],
    "Formas": [("M5.75,17.25 C7.5,9.5 16.5,14.5 18.25,6.75", "t"), (ret(3.75, 15.75, 4, 4, 1), "t"),
               (ret(16.25, 4.25, 4, 4, 1), "t"), ("M5.75,15.75 V11.5", "t"), (circulo(5.75, 10.25, 1), "c")],
    "Planta": [("M4.75,19.25 V4.75 L19.25,19.25 Z", "t"), ("M8.25,15.75 V13 L11,15.75 Z", "t"),
               ("M8,19.25 V17.5", "t"), ("M11.25,19.25 V17.5", "t"), ("M14.5,19.25 V17.5", "t")],
    "Desenho": [("M17.2,3.9 L20.1,6.8 L12.6,14.3 L9.4,14.6 L9.7,11.4 Z", "t"),
                ("M3.75,18.75 C5.5,16 7,16 8.25,17.75 C9.5,19.5 11,19.5 13,17.25", "t")],
    "Legenda": [(ret(3.25, 5.25, 17.5, 13.5, 2.75), "t"), ("M6.75,12.75 H9.75", "t"), ("M12,12.75 H17.25", "t"),
                ("M6.75,15.5 H14.25", "t")],
    "Fala": [("M6.25,4.75 H17.75 A2.5,2.5 0 0 1 20.25,7.25 V14.25 A2.5,2.5 0 0 1 17.75,16.75 H11.75 L7.5,20 V16.75 H6.25 "
              "A2.5,2.5 0 0 1 3.75,14.25 V7.25 A2.5,2.5 0 0 1 6.25,4.75 Z", "t"), ("M7.75,9 H16.25", "t"),
             ("M7.75,12.25 H13", "t")],
}

# Vetores dos widgets, em branco: o widget pinta pela tinta
WIDGET = {"Camera": "escanear", "Search": "buscar", "Plus": "mais", "Pages": "abrir", "Convert": "converter", "Merge": "juntar",
          "Split": "dividir", "Reorder": "organizar", "Compress": "comprimir", "Image": "fotos", "Ocr": "texto", "Sign": "assinar",
          "Form": "formulario"}
AZUL_ATALHO = "#1F4FBF"  # cor da câmera no atalho Escanear do ícone do app

ROTULOS = {
    "Search": "Buscar", "More": "Mais", "Plus": "Abrir", "Clock": "Recentes", "Tools": "Ferramentas", "Back": "Voltar",
    "ArrowLeft": "Mover antes", "ArrowRight": "Mover depois", "ChevronRight": "Abrir", "ChevronDown": "Expandir",
    "ChevronUp": "Recolher", "Close": "Fechar", "Check": "Concluir", "Share": "Enviar", "Save": "Salvar", "Trash": "Apagar",
    "Undo": "Desfazer", "Rotate": "Girar", "Info": "Informações", "Mic": "Falar", "Remove": "Tirar", "Moon": "Noturno",
    "List": "Sumário", "Prender": "Fixar", "Soltar": "Desafixar", "Convert": "Converter", "Mark": "Marcar",
    "Pen": "Caneta", "Text": "Texto", "Sign": "Assinar", "Pages": "Páginas", "ToPdf": "Em PDF", "Ocr": "Ler texto",
    "Merge": "Juntar", "Split": "Dividir", "Reorder": "Organizar", "Rename": "Renomear", "Pasta": "Pasta", "Compress": "Comprimir",
    "Image": "Fotos",
    "Underline": "Sublinhar", "Strike": "Riscar", "Note": "Nota", "Watermark": "Marca-d'água", "Header": "Cabeçalho",
    "Clean": "Limpar", "Blank": "Em branco", "Insert": "Inserir", "Compare": "Comparar", "Ruler": "Medir", "Play": "Ouvir", "Pause": "Pausar",
    "Form": "Preencher", "Lock": "Senha", "Redact": "Tarjar", "Copy": "Copiar", "SelectAll": "Tudo", "Camera": "Escanear", "Bolt": "Flash", "Lamp": "Lanterna", "Crop": "Recortar", "Magic": "Filtro",
    "Auto": "Automático", "Expand": "Foto inteira", "Memo": "DOCX", "Noticia": "ODT", "Rico": "RTF", "Lista": "MD",
    "Globo": "HTML", "Livro": "EPUB", "Grade": "XLSX", "Calculo": "ODS", "Dados": "CSV", "Colchetes": "JSON",
    "Quadro": "PPTX", "Slide": "ODP", "Foto": "JPG", "Fotos": "WEBP", "Formas": "SVG", "Planta": "DXF",
    "Desenho": "ODG", "Legenda": "SRT", "Fala": "VTT",
}

CABECALHO_KT = """// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
// Desenho próprio. Gerado por scripts/icones.py: não edite à mão.
package {pacote}.ui.common

/** Ícones do app. */
enum class G {{
    {nomes}
}}

/** Um traço do ícone, na grade de 24. Espessura zero quer dizer forma preenchida. */
internal class Traco(val d: String, val espessura: Float)

internal object Desenhos {{
    /** Lado da grade dos desenhos. */
    const val LADO = 24f

    fun tracos(g: G): List<Traco> = when (g) {{
{corpo}
    }}
}}
"""


def tracos(partes):
    for d, tipo in partes:
        if tipo in ("c", "cb"):
            yield d, 0.0
        if tipo in ("t", "cb"):
            yield d, TRACO if tipo == "t" else BORDA


def kotlin(pacote):
    corpo = []
    for nome, partes in ICONES.items():
        corpo.append(f"        G.{nome} -> listOf(")
        corpo += [f'            Traco("{d}", {e:g}f),' for d, e in tracos(partes)]
        corpo.append("        )")
    nomes, linha = [], []
    for n in ICONES:
        if linha and len(", ".join(linha + [n])) > 110:
            nomes.append(", ".join(linha))
            linha = []
        linha.append(n)
    nomes.append(", ".join(linha))
    return CABECALHO_KT.format(pacote=pacote, nomes=",\n    ".join(nomes), corpo="\n".join(corpo))


def vetor_android(partes, cor="#FFFFFF"):
    saida = ['<?xml version="1.0" encoding="utf-8"?>\n',
             "<!-- SPDX-License-Identifier: GPL-3.0-or-later -->\n",
             "<!-- Desenho próprio. Gerado por scripts/icones.py: não edite à mão. -->\n",
             '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
             '    android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">\n']
    for d, e in tracos(partes):
        if e == 0:
            saida.append(f'    <path android:pathData="{d}" android:fillColor="{cor}" />\n')
        else:
            saida.append(f'    <path android:pathData="{d}" android:strokeColor="{cor}" android:strokeWidth="{e:g}" '
                         'android:strokeLineCap="round" android:strokeLineJoin="round" />\n')
    saida.append("</vector>\n")
    return "".join(saida)


# ---------- prévia ----------

def grupo_svg(partes, cor, x, y, tamanho):
    out = [f'<g transform="translate({x:g},{y:g}) scale({tamanho / 24:g})">']
    for d, e in tracos(partes):
        if e == 0:
            out.append(f'<path d="{d}" fill="{cor}"/>')
        else:
            out.append(f'<path d="{d}" fill="none" stroke="{cor}" stroke-width="{e:g}" '
                       'stroke-linecap="round" stroke-linejoin="round"/>')
    out.append("</g>")
    return "".join(out)


def _texto(x, y, t, cor, tam=15, peso=400, ancora="start"):
    return (f'<text x="{x:g}" y="{y:g}" fill="{cor}" font-family="Roboto, Noto Sans, DejaVu Sans, sans-serif" '
            f'font-size="{tam}" font-weight="{peso}" text-anchor="{ancora}">{t}</text>')


def previa(escuro):
    fundo = "#000000" if escuro else "#F6F6F6"
    texto = "#FAFAFA" if escuro else "#111111"
    sec = "#A0A0A0" if escuro else "#6B6B6B"
    cartao = "#1C1C1C" if escuro else "#FFFFFF"
    ativo = "#3A3A3A" if escuro else "#E6E6E6"
    azul = "#8AB4FF" if escuro else "#1F4FBF"
    azul_fundo = "#22314F" if escuro else "#E8EEFB"
    L, col, cel = 1600, 9, 165
    n_linhas = math.ceil(len(ICONES) / col)
    y0 = 100 + n_linhas * cel + 30
    A = y0 + 560
    g = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{L}" height="{A}" viewBox="0 0 {L} {A}">',
         f'<rect width="{L}" height="{A}" fill="{fundo}"/>',
         _texto(60, 70, "Documentos · ícones da interface" + (" · escuro" if escuro else " · claro"), texto, 30, 600)]
    for i, nome in enumerate(ICONES):
        x, y = 60 + (i % col) * cel, 100 + (i // col) * cel
        lado = cel - 18
        g.append(f'<rect x="{x}" y="{y}" width="{lado}" height="{lado}" rx="32" fill="{cartao}"/>')
        g.append(grupo_svg(ICONES[nome], texto, x + 28, y + 14, 90))
        g.append(grupo_svg(ICONES[nome], sec, x + lado - 30, y + 10, 24))
        g.append(_texto(x + lado / 2, y + lado - 14, ROTULOS[nome], sec, 16, 400, "middle"))
    g.append(_texto(60, y0, "Nas telas (dp × 2)", sec, 20))
    y0 += 24
    w, h = 470, 490

    # 1. aba Ferramentas e barra de baixo
    x0 = 60
    g.append(f'<rect x="{x0}" y="{y0}" width="{w}" height="{h}" rx="28" fill="{fundo}" stroke="{ativo}" stroke-width="2"/>')
    g.append(_texto(x0 + 28, y0 + 66, "Ferramentas", texto, 32, 500))
    g.append(grupo_svg(ICONES["Search"], texto, x0 + w - 76, y0 + 32, 48))
    g.append(f'<rect x="{x0 + 24}" y="{y0 + 92}" width="{w - 48}" height="72" rx="24" fill="{azul_fundo}"/>')
    g.append(grupo_svg(ICONES["Camera"], azul, x0 + 46, y0 + 108, 40))
    g.append(_texto(x0 + 100, y0 + 137, "Escanear", azul, 22, 500))
    g.append(f'<rect x="{x0 + 24}" y="{y0 + 178}" width="{w - 48}" height="196" rx="24" fill="{cartao}"/>')
    for k, (n, rot) in enumerate((("Merge", "Juntar PDF"), ("Split", "Dividir PDF"), ("Compress", "Comprimir"),
                                  ("Ocr", "Ler texto"))):
        yy = y0 + 190 + k * 46
        g.append(grupo_svg(ICONES[n], texto, x0 + 44, yy + 2, 36))
        g.append(_texto(x0 + 98, yy + 28, rot, texto, 21))
        g.append(grupo_svg(ICONES["ChevronRight"], sec, x0 + w - 70, yy + 8, 26))
    bx, by, bw, bh = x0 + 24, y0 + h - 100, w - 48, 80
    g.append(f'<rect x="{bx}" y="{by}" width="{bw}" height="{bh}" rx="40" fill="{cartao}"/>')
    for j, (n, rot) in enumerate((("Clock", "Recentes"), ("Tools", "Ferramentas"))):
        cx = bx + bw / 4 + j * bw / 2
        if j == 1:
            g.append(f'<rect x="{cx - 90:g}" y="{by + 8}" width="180" height="{bh - 16}" rx="32" fill="{ativo}"/>')
        g.append(grupo_svg(ICONES[n], texto, cx - 17, by + 10, 34))
        g.append(_texto(cx, by + 66, rot, texto, 16, 400, "middle"))

    # 2. leitor de PDF com a barra de edição
    x0 = 565
    g.append(f'<rect x="{x0}" y="{y0}" width="{w}" height="{h}" rx="28" fill="{ativo}"/>')
    g.append(f'<circle cx="{x0 + 52}" cy="{y0 + 50}" r="30" fill="{cartao}"/>')
    g.append(grupo_svg(ICONES["Back"], texto, x0 + 34, y0 + 32, 36))
    g.append(_texto(x0 + 96, y0 + 58, "Contrato.pdf", texto, 22, 500))
    for j, n in enumerate(("Save", "Search", "More")):
        g.append(grupo_svg(ICONES[n], azul if n == "Save" else texto, x0 + w - 170 + j * 52, y0 + 32, 36))
    g.append(f'<rect x="{x0 + 70}" y="{y0 + 100}" width="{w - 140}" height="250" rx="8" fill="{cartao}"/>')
    for k, larg in enumerate((260, 300, 240, 290, 180, 270, 220)):
        g.append(f'<rect x="{x0 + 100}" y="{y0 + 130 + k * 28}" width="{larg}" height="8" rx="4" fill="{ativo}"/>')
    g.append(f'<rect x="{x0 + 98}" y="{y0 + 182}" width="174" height="16" rx="3" fill="{azul}" opacity="0.28"/>')
    g.append(f'<rect x="{x0 + 24}" y="{y0 + h - 116}" width="{w - 48}" height="92" rx="46" fill="{cartao}"/>')
    for j, (n, rot) in enumerate((("Mark", "Marcar"), ("Pen", "Caneta"), ("Text", "Texto"), ("Sign", "Assinar"),
                                  ("Pages", "Páginas"))):
        cx = x0 + 70 + j * (w - 140) / 4
        cor = azul if j == 0 else texto
        g.append(grupo_svg(ICONES[n], cor, cx - 18, y0 + h - 104, 36))
        g.append(_texto(cx, y0 + h - 44, rot, cor, 16, 400, "middle"))

    # 3. conversor (formatos) e câmera do scanner
    x0 = 1070
    g.append(f'<rect x="{x0}" y="{y0}" width="{w}" height="{h - 160}" rx="28" fill="{cartao}"/>')
    g.append(_texto(x0 + 28, y0 + 52, "Converter para", texto, 24, 500))
    for k, (n, rot) in enumerate((("Memo", "Word (DOCX)"), ("Grade", "Planilha (XLSX)"), ("Quadro", "Apresentação (PPTX)"),
                                  ("Livro", "Livro (EPUB)"), ("Foto", "Imagem (JPG)"))):
        yy = y0 + 76 + k * 48
        g.append(f'<rect x="{x0 + 24}" y="{yy}" width="40" height="40" rx="12" fill="{azul_fundo}"/>')
        g.append(grupo_svg(ICONES[n], azul, x0 + 30, yy + 6, 28))
        g.append(_texto(x0 + 80, yy + 28, rot, texto, 20))
        if k == 0:
            g.append(grupo_svg(ICONES["Check"], azul, x0 + w - 64, yy + 4, 32))
    cy = y0 + h - 140
    g.append(f'<rect x="{x0}" y="{cy}" width="{w}" height="140" rx="28" fill="#111214"/>')
    for j, n in enumerate(("Bolt", "Image", None, "Magic", "Expand")):
        cx = x0 + 60 + j * (w - 120) / 4
        if n is None:
            g.append(f'<circle cx="{cx:g}" cy="{cy + 70}" r="42" fill="#FFFFFF"/>')
            g.append(f'<circle cx="{cx:g}" cy="{cy + 70}" r="34" fill="none" stroke="#111214" stroke-width="3"/>')
        else:
            g.append(f'<circle cx="{cx:g}" cy="{cy + 70}" r="30" fill="#26282C"/>')
            g.append(grupo_svg(ICONES[n], "#FFFFFF", cx - 18, cy + 52, 36))
    g.append("</svg>")
    return "".join(g)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--previa", type=pathlib.Path)
    args = ap.parse_args()
    raiz = pathlib.Path(__file__).resolve().parents[1]
    gradle = (raiz / "app/build.gradle.kts").read_text(encoding="utf-8")
    pacote = gradle.split('namespace = "', 1)[1].split('"', 1)[0]
    kt = raiz / "app/src/main/java" / pacote.replace(".", "/") / "ui/common/Desenhos.kt"
    kt.write_text(kotlin(pacote), encoding="utf-8")
    drawable = raiz / "app/src/main/res/drawable"
    for nome, arquivo in WIDGET.items():
        (drawable / f"widget_ic_{arquivo}.xml").write_text(vetor_android(ICONES[nome]), encoding="utf-8")
    (drawable / "ic_camera.xml").write_text(vetor_android(ICONES["Camera"], AZUL_ATALHO), encoding="utf-8")
    if args.previa:
        import cairosvg
        pasta_svg = args.previa / "svg"
        pasta_svg.mkdir(parents=True, exist_ok=True)
        for nome, partes in ICONES.items():
            svg = ('<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24">'
                   + grupo_svg(partes, "#000", 0, 0, 24) + "</svg>")
            (pasta_svg / f"{nome}.svg").write_text(svg, encoding="utf-8")
        for escuro, nome in ((False, "previa-claro"), (True, "previa-escuro")):
            cairosvg.svg2png(bytestring=previa(escuro).encode(), write_to=str(args.previa / f"{nome}.png"))


if __name__ == "__main__":
    main()
