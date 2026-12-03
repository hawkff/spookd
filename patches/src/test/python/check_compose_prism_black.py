# Offline regression check: pass the base, amoled=false, and amoled=true
# BasePrismColorsV2.smali files from baksmali disassemble -l, in that order.
import re
import sys
from pathlib import Path


def initializer(path):
    body = re.search(
        r"^\.method [^\n]* <clinit>\(\)V\n(.*?)^\.end method",
        Path(path).read_text(), re.M | re.S,
    )
    assert body, "Missing BasePrismColorsV2 initializer"
    return [line for line in map(str.strip, body[1].splitlines()) if line and not line.startswith("#")]


def check_compose_prism_black(base, opt_out, opt_in):
    stock, off, on = map(initializer, (base, opt_out, opt_in))
    assert off == stock, "Opt-out must leave the entire native initializer intact"
    store = next(
        i for i, line in enumerate(stock)
        if line.startswith("sput-wide ") and line.endswith("->GRAY_1600:J")
    )
    native = store - 2
    wide = re.fullmatch(r"const-wide(?:/\w+)? (v(\d+)), \S+", stock[native])
    assert wide and stock[native + 1].startswith(f"shl-long/2addr {wide[1]}, ")
    low, high = wide[1], f"v{int(wide[2]) + 1}"

    sdk, cutoff, branch, black, jump, stock_label, stock_literal, pack_label = on[native:native + 8]
    assert stock_label.startswith(":") and pack_label.startswith(":") and stock_label != pack_label
    assert sdk == f"sget {low}, Landroid/os/Build$VERSION;->SDK_INT:I"
    assert cutoff == f"const/16 {high}, 0x1f"
    assert branch == f"if-ge {low}, {high}, {stock_label}", "API 31 must enter the stock literal"
    assert black == f"const-wide {low}, 0xff000000L", "API 30 must load black"
    assert jump in (f"goto {pack_label}", f"goto/16 {pack_label}", f"goto/32 {pack_label}"), (
        "API 30 must jump to the shared packing shift"
    )
    assert on[:native] + [stock_literal] + on[native + 8:] == stock, "Keep the native literal and continuation"


if __name__ == "__main__":
    check_compose_prism_black(*sys.argv[1:])
