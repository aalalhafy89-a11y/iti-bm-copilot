#!/usr/bin/env python3
"""Builds the synthetic knowledge-base corpus.

Sources live in corpus-src/*.md. Documents listed in PDF_DOCS are rendered to PDF
(one numbered page per top-level section, plus a cover page) so citations can point to
exact pages; the others are copied as Markdown. Output: corpus/.

Usage: python3 tools/build_corpus.py   (requires: pip install reportlab)
"""
import pathlib
import re
import shutil

from reportlab.lib.pagesizes import A4
from reportlab.lib.styles import ParagraphStyle, getSampleStyleSheet
from reportlab.lib.units import cm
from reportlab.platypus import PageBreak, Paragraph, SimpleDocTemplate, Spacer

ROOT = pathlib.Path(__file__).resolve().parent.parent
SRC = ROOT / "corpus-src"
OUT = ROOT / "corpus"
DISCLAIMER = "SYNTHETIC TRAINING DOCUMENT - fictional data, not an official bank publication"
PDF_DOCS = {
    "debit-cards-guide", "credit-cards-guide", "lost-stolen-card-procedure", "kyc-account-opening",
    "savings-certificates", "personal-loans", "fees-and-charges-schedule", "complaints-handling",
}

styles = getSampleStyleSheet()
BODY = ParagraphStyle("body", parent=styles["BodyText"], fontName="Helvetica", fontSize=12, leading=18, spaceAfter=8)
BULLET = ParagraphStyle("bullet", parent=BODY, leftIndent=18, bulletIndent=6)
H1 = ParagraphStyle("h1", parent=styles["Title"], fontName="Helvetica-Bold", fontSize=22, leading=28, spaceAfter=24)
H2 = ParagraphStyle("h2", parent=styles["Heading2"], fontName="Helvetica-Bold", fontSize=15, leading=20, spaceAfter=12)
META = ParagraphStyle("meta", parent=BODY, fontSize=12, leading=20)


def esc(s):
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def render_pdf(md_path, pdf_path):
    text = md_path.read_text(encoding="utf-8")
    title = re.search(r"^# (.+)$", text, re.M).group(1).strip()
    story = []
    first_section = True
    for block in re.split(r"\n\s*\n", text):
        block = block.strip()
        if not block:
            continue
        if block.startswith("# "):
            story.append(Spacer(1, 4 * cm))
            story.append(Paragraph(esc(block[2:]), H1))
            continue
        if block.startswith("## "):
            story.append(PageBreak())
            first_section = False
            story.append(Paragraph(esc(block[3:]), H2))
            continue
        lines = block.splitlines()
        if all(l.startswith("- ") or re.match(r"^\d+\. ", l) for l in lines):
            for l in lines:
                story.append(Paragraph(esc(re.sub(r"^(- |\d+\. )", "", l)), BULLET, bulletText="•"))
            continue
        if first_section:  # metadata block on the cover page
            for l in lines:
                story.append(Paragraph(esc(l), META))
            story.append(Spacer(1, 1 * cm))
            story.append(Paragraph(esc(DISCLAIMER), META))
            continue
        story.append(Paragraph(esc(" ".join(lines)), BODY))

    def footer(canvas, doc):
        canvas.saveState()
        canvas.setFont("Helvetica", 8)
        canvas.drawString(2 * cm, 1.2 * cm, DISCLAIMER)
        canvas.drawRightString(A4[0] - 2 * cm, 1.2 * cm, f"Page {doc.page}")
        canvas.restoreState()

    doc = SimpleDocTemplate(str(pdf_path), pagesize=A4, title=title, author="Training corpus generator",
                            leftMargin=2.5 * cm, rightMargin=2.5 * cm, topMargin=2.5 * cm, bottomMargin=2.5 * cm)
    doc.build(story, onFirstPage=footer, onLaterPages=footer)


def main():
    OUT.mkdir(exist_ok=True)
    for f in OUT.iterdir():
        f.unlink()
    for md in sorted(SRC.glob("*.md")):
        if md.stem in PDF_DOCS:
            render_pdf(md, OUT / (md.stem + ".pdf"))
        else:
            text = md.read_text(encoding="utf-8")
            text = re.sub(r"^(# .+\n)", r"\1\n" + DISCLAIMER + "\n", text, count=1, flags=re.M)
            (OUT / md.name).write_text(text, encoding="utf-8")
    print("corpus written to", OUT)


if __name__ == "__main__":
    main()
