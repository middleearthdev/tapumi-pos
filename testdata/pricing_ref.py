# Independent reference for docs/ORDERS.md pricing; generates testdata/pricing_vectors.json
import json, sys

def rdiv(a, b):  # round half up, a>=0, b>0
    return (2*a + b) // (2*b)

def pct(a, bp):
    return rdiv(a*bp, 10000)

def price(v):
    s = v["settings"]
    lines = []
    for l in v["lines"]:
        gross = l["unitPrice"] * l["qty"]
        d = l.get("discount")
        disc = 0
        if d:
            disc = pct(gross, d["value"]) if d["kind"] == "percent" else d["value"]
            disc = min(disc, gross)
        lines.append(dict(gross=gross, discount=disc, net=gross-disc, taxable=l["taxable"], service=l["serviceApplies"]))
    sum_net = sum(x["net"] for x in lines)
    od = v.get("orderDiscount")
    odisc = 0
    if od and sum_net > 0:
        odisc = pct(sum_net, od["value"]) if od["kind"] == "percent" else od["value"]
        odisc = min(odisc, sum_net)
    shares = [0]*len(lines)
    if odisc:
        for i, x in enumerate(lines):
            shares[i] = odisc * x["net"] // sum_net
        rest = odisc - sum(shares)
        big = max(range(len(lines)), key=lambda i: (lines[i]["net"], -i))
        shares[big] += rest
    out = []
    for i, x in enumerate(lines):
        net = x["net"] - shares[i]
        out.append(dict(gross=x["gross"], discount=x["discount"], orderDiscount=shares[i], net=net))
        x["final"] = net
    subtotal = sum(x["final"] for x in lines)
    svc_base = sum(x["final"] for x in lines if x["service"])
    service = pct(svc_base, s["serviceRateBp"])
    tax_base = sum(x["final"] for x in lines if x["taxable"]) + (service if s["serviceTaxable"] else 0)
    if s["taxInclusive"]:
        tax = tax_base - rdiv(tax_base*10000, 10000 + s["taxRateBp"]) if s["taxRateBp"] else 0
        total = subtotal + service
    else:
        tax = pct(tax_base, s["taxRateBp"])
        total = subtotal + service + tax
    gross = sum(x["gross"] for x in out)
    return dict(lines=out, gross=gross, discountTotal=gross-subtotal, subtotal=subtotal, service=service, tax=tax, total=total)

def cash_round(due, unit, mode):
    if mode == "none" or unit == 0:
        return due
    r = due // unit * unit if mode == "down" else rdiv(due, unit) * unit
    return due if r == 0 else r

S = lambda tr=0, inc=False, sr=0, st=True: dict(taxRateBp=tr, taxInclusive=inc, serviceRateBp=sr, serviceTaxable=st)
L = lambda p, q=1, t=True, s=True, d=None: dict(unitPrice=p, qty=q, taxable=t, serviceApplies=s, **({"discount": d} if d else {}))
P = lambda v: dict(kind="percent", value=v)
A = lambda v: dict(kind="amount", value=v)

cases = [
 ("no tax, no service", S(), [L(18000, 2), L(25000)], None),
 ("tax 10% exclusive", S(1000), [L(18000, 2), L(25000)], None),
 ("tax 10% + service 5% taxable", S(1000, False, 500, True), [L(18000, 2), L(25000)], None),
 ("tax 10% + service 5% not taxable", S(1000, False, 500, False), [L(18000, 2), L(25000)], None),
 ("tax 11% rounding half up", S(1100), [L(12345)], None),
 ("tax inclusive 10%", S(1000, True), [L(22000), L(11000, 3)], None),
 ("tax inclusive with service taxable", S(1000, True, 500, True), [L(20000), L(15000)], None),
 ("line discount percent and amount", S(1000), [L(20000, 2, d=P(1000)), L(15000, d=A(5000))], None),
 ("line discount capped at gross", S(1000), [L(10000, d=A(15000)), L(8000)], None),
 ("order discount split with untaxed line", S(1000, False, 500, True), [L(30000), L(10000, t=False, s=False), L(5000, 3)], A(10000)),
 ("order discount percent remainder to largest", S(1000), [L(3333), L(3333), L(3334)], P(1500)),
 ("order discount larger than subtotal", S(1000), [L(5000), L(2000)], A(99999)),
 ("modifier-priced line qty 3", S(1000, False, 1000, True), [L(18000 + 3000 + 0, 3), L(7000, t=False)], P(500)),
 ("zero price item", S(1000), [L(0), L(15000)], None),
 ("large amounts do not overflow", S(1000, False, 1000, True), [L(90_000_000, 1000), L(99_999_999, 999)], P(333)),
]
vectors = []
for name, s, lines, od in cases:
    v = dict(name=name, settings=s, lines=lines)
    if od: v["orderDiscount"] = od
    v["expect"] = price(v)
    vectors.append(v)
rounding = []
for due, unit, mode in [(45550,100,"down"),(45550,100,"nearest"),(45549,100,"nearest"),(45250,500,"nearest"),(45249,500,"nearest"),(45999,1000,"down"),(45500,1000,"nearest"),(45500,0,"none"),(100,1000,"down")]:
    rounding.append(dict(due=due, unit=unit, mode=mode, expect=cash_round(due, unit, mode)))
json.dump(dict(pricing=vectors, cashRounding=rounding), sys.stdout, indent=1)
print()
