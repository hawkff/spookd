"""Pass the selected and unselected baksmali (-l) owner-menu class files."""
import re
import sys
from pathlib import Path


class Menu:
    def __init__(self, listener):
        self.listener = listener


def instructions(body):
    return [s for line in body.splitlines() if (s := line.strip()) and not s.startswith((".", "#"))]


def check(smali, off):
    owner = re.search(r"^\.class .* (L[^;]+;)$", smali, re.M)[1]
    (signature, body), = [(s, b) for s, b in re.findall(
        r"^\.method ([^\n]*)\n(.*?)^\.end method", smali, re.M | re.S
    ) if "->isOwnerHighlightMenuItem(" in b]
    params = re.findall(r"\[*L[^;]+;|\[*[ZBSCIFJD]", signature.split("(")[1].split(")")[0])
    code = instructions(body)
    tag = next(i for i, s in enumerate(code) if "->isOwnerHighlightMenuItem(" in s)
    assert code[tag + 2].startswith("if-eqz ")
    stock = code[tag + 2].split()[-1]
    native = re.search(r"^\.method " + re.escape(signature) + r"\n(.*?)^\.end method", off, re.M | re.S)
    stock_entry = code.index(stock) + 1
    assert code[stock_entry:stock_entry + 3] == instructions(native[1])[:3]
    field = re.search(r"iget-object \w+, \w+, (\S+->\w+:Landroid/content/DialogInterface\$OnDismissListener;)", body)[1]
    assert field.startswith(owner + "->")
    marker, original, newer = object(), object(), object()
    menu = Menu(original)

    def click(entry, captured):
        values = {owner: menu, "Ljava/lang/CharSequence;": entry,
                  "Landroid/content/DialogInterface$OnDismissListener;": captured}
        regs = {f"p{i}": values.get(t) for i, t in enumerate(params)}
        pc, copies = 0, 0
        for _ in range(32):
            instruction = code[pc]
            pc += 1
            if instruction == stock:
                return "stock", copies
            if instruction.startswith(":"):
                continue
            op, *args = instruction.replace(",", "").split()
            if op == "move-object/from16":
                regs[args[0]] = regs[args[1]]
            elif "->isOwnerHighlightMenuItem(" in instruction:
                reg, = re.findall(r"[vp]\d+", instruction)
                result = regs[reg] is marker
            elif op == "move-result":
                regs[args[0]] = result
            elif op == "if-eqz":
                if not regs[args[0]]:
                    pc = code.index(args[1])
            elif op == "if-ne":
                if regs[args[0]] is not regs[args[1]]:
                    pc = code.index(args[2])
            elif op == "iget-object" and args[2] == field:
                regs[args[0]] = regs[args[1]].listener
            elif op == "const/4" and args[1] == "0x0":
                regs[args[0]] = None
            elif op == "iput-object" and args[2] == field:
                regs[args[1]].listener = regs[args[0]]
            elif "->onOwnerHighlightMenuClick(" in instruction:
                a, b = re.findall(r"[vp]\d+", instruction)
                assert regs[a] is menu and regs[b] is captured and menu.listener is None
                copies += 1
                menu.listener = newer  # A dismiss callback opened another sheet.
            elif op == "return-void":
                return "handled", copies
            else:
                raise AssertionError(instruction)
        raise AssertionError("Unexpected click loop")

    assert click("stock row", original) == ("stock", 0) and menu.listener is original
    assert click(marker, original) == ("handled", 1) and menu.listener is newer
    assert click(marker, original) == ("handled", 0) and menu.listener is newer
    menu.listener = None
    assert click(marker, original) == ("handled", 0) and menu.listener is None
    assert click(marker, None) == ("handled", 0)


if __name__ == "__main__":
    check(*(Path(p).read_text() for p in sys.argv[1:]))
