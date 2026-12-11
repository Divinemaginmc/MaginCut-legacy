#!/usr/bin/env python3
"""Builds the MAGIN X "psych2e" knowledge pack from the open textbook Psychology 2e (OpenStax, Rice University).

Source: https://github.com/openstax/osbooks-psychology (CNXML). Licence of the source: CC BY-NC-SA 4.0 —
the generated pack keeps the attribution header and the same licence, and MAGIN X is free (non-commercial).
Usage: python3 tools/maginx_psych2e.py /path/to/osbooks-psychology  > maginx/src/main/assets/knowledge/psych2e.md
Output: one "## Chapter › Section › Part" block per chunk (body text, summaries and key terms), so the on-phone
retriever (ai/Knowledge.kt) can pull the most relevant textbook passages into the prompt.
"""
import re
import sys
import xml.etree.ElementTree as ET

NS = {"c": "http://cnx.rice.edu/cnxml", "col": "http://cnx.rice.edu/collxml", "md": "http://cnx.rice.edu/mdml"}
C = "{http://cnx.rice.edu/cnxml}"
SKIP_SECTIONS = {"review-questions", "critical-thinking", "personal-application", "references"}
SKIP_TAGS = {C + t for t in ("figure", "media", "image", "exercise", "label", "caption")}
CHUNK = 1700


def clean(s):
    s = s.replace("\u00a0", " ").replace("’", "'").replace("“", '"').replace("”", '"')
    s = re.sub(r"\s+", " ", s)
    s = re.sub(r"\(\s*(?:and|,|;)?\s*\)", "", s)
    s = re.sub(r"\s+([,.;:!?)])", r"\1", s)
    s = re.sub(r"\(\s+", "(", s)
    return re.sub(r"\s+", " ", s).strip()


def text_of(el):
    """Inline text of an element, skipping figures and exercises."""
    out = []

    def walk(e):
        if e.tag in SKIP_TAGS:
            if e.tail:
                out.append(e.tail)
            return
        if e.text:
            out.append(e.text)
        for ch in e:
            walk(ch)
            pass
        if e.tail and e is not el:
            out.append(e.tail)

    walk(el)
    return clean(" ".join(out))


def blocks(el):
    """Paragraph-level blocks (paras, list items, notes, tables) inside el, in order."""
    res = []
    for ch in el:
        tag = ch.tag
        cls = ch.get("class", "")
        if tag in SKIP_TAGS or tag == C + "title":
            continue
        if tag == C + "section":
            continue  # handled separately
        if tag == C + "note":
            if "link-to-learning" in cls:
                continue
            lab = ch.find("c:label", NS)
            ttl = ch.find("c:title", NS)
            head = clean((ttl.text if ttl is not None and ttl.text else "") or (lab.text if lab is not None and lab.text else ""))
            inner = blocks(ch)
            if inner:
                res.append((f"[{head}] " if head else "") + inner[0])
                res.extend(inner[1:])
            continue
        if tag == C + "list":
            for it in ch.findall("c:item", NS):
                t = text_of(it)
                if t:
                    res.append("- " + t)
            continue
        if tag == C + "table":
            rows = []
            for row in ch.iter(C + "row"):
                cells = [text_of(e) for e in row.findall("c:entry", NS)]
                if any(cells):
                    rows.append(" | ".join(cells))
            if rows:
                res.append("Table: " + " ; ".join(rows))
            continue
        if tag in (C + "para", C + "quote", C + "equation"):
            t = text_of(ch)
            if t:
                res.append(t)
            continue
        res.extend(blocks(ch))
    return res


def chunks(paras):
    out, cur = [], ""
    for p in paras:
        if cur and len(cur) + len(p) + 1 > CHUNK:
            out.append(cur)
            cur = ""
        while len(p) > CHUNK:
            cut = p.rfind(". ", 0, CHUNK)
            cut = cut + 1 if cut > CHUNK // 3 else CHUNK
            out.append((cur + "\n" + p[:cut]).strip())
            cur, p = "", p[cut:].strip()
        cur = (cur + "\n" + p).strip()
    if cur:
        out.append(cur)
    return out


def emit(title, body):
    body = "\n".join(("\\" + l if l.startswith("#") else l) for l in body.splitlines())
    print(f"## {title}\n{body}\n")


def module(path, chapter_no, chapter):
    root = ET.parse(path).getroot()
    mtitle = clean(root.find("c:title", NS).text or "")
    content = root.find("c:content", NS)
    base = f"Psychology 2e · Ch {chapter_no} {chapter} › {mtitle}"
    intro = blocks(content)
    for i, ch in enumerate(chunks(intro)):
        emit(base + (f" (part {i + 1})" if i else ""), ch)

    def section(sec, prefix):
        cls = sec.get("class", "")
        if any(c in cls for c in SKIP_SECTIONS):
            return
        t = sec.find("c:title", NS)
        st = clean(t.text) if t is not None and t.text else ""
        if "summary" in cls:
            st = "Summary"
        name = f"{prefix} › {st.title() if st.isupper() else st}" if st else prefix
        paras = blocks(sec)
        for i, ch in enumerate(chunks(paras)):
            emit(name + (f" (part {i + 1})" if i else ""), ch)
        for sub in sec.findall("c:section", NS):
            section(sub, name)

    for sec in content.findall("c:section", NS):
        section(sec, base)
    gl = root.find("c:glossary", NS)
    if gl is not None:
        terms = []
        for d in gl.findall("c:definition", NS):
            term = d.find("c:term", NS)
            meaning = d.find("c:meaning", NS)
            if term is not None and meaning is not None:
                terms.append(f"- {text_of(term)}: {text_of(meaning)}")
        for i, ch in enumerate(chunks(terms)):
            emit(f"{base} › Key terms" + (f" (part {i + 1})" if i else ""), ch)


def main():
    repo = sys.argv[1]
    col = ET.parse(f"{repo}/collections/psychology-2e.collection.xml").getroot()
    print("# Psychology 2e — knowledge pack for MAGIN X\n")
    print("Source text: Psychology 2e by Rose M. Spielman, William J. Jenkins and Marilyn D. Lovett, OpenStax (Rice")
    print("University), 2020, https://openstax.org/details/books/psychology-2e — licensed CC BY-NC-SA 4.0. Converted to")
    print("plain text chunks (figures, exercises and links removed) for on-device retrieval. Same licence applies.\n")
    no = 0
    for sub in col.find("col:content", NS).findall("col:subcollection", NS):
        no += 1
        chapter = clean(sub.find("md:title", NS).text)
        for m in sub.find("col:content", NS).findall("col:module", NS):
            module(f"{repo}/modules/{m.get('document')}/index.cnxml", no, chapter)


if __name__ == "__main__":
    main()
