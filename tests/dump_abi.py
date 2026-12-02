"""Checked layout and address decoding for the SSAHPMD1 dump format."""
def callee_pc(key):
    if not 0 <= key < 1 << 46:
        raise ValueError("callee key exceeds 46 bits")
    return ((key & ((1 << 45)-1)) << 2) | ((key >> 45) << 1)

def validate_layout(h,payload_size):
    if h["version"] != 1 or h["xlen"] != 64:
        raise ValueError("unsupported dump version or XLEN")
    count,size=h["hpe_record_num"],h["hpe_record_bytes"]
    if not 1 <= h["nextfree"] <= count+1:
        raise ValueError("incomplete epoch or invalid nextfree")
    if count!=1024 or size!=128 or h["dict_bytes"]!=4096 or h["stack_bytes"]!=2048:
        raise ValueError("unknown v1 arena layout")
    if h["hpe_records_bytes"] != count*size:
        raise ValueError("inconsistent record array size")
    expected=h["hpe_records_bytes"]+h["dict_bytes"]+h["stack_bytes"]
    if h["total_bytes"]!=expected or payload_size!=expected or h["region_low"]+expected!=h["sc_base"]:
        raise ValueError("arena bounds or file length disagree")
    offsets=[v for k,v in h.items() if k.startswith("hpe_") and k.endswith("_off")]
    if len(set(offsets))!=len(offsets) or any(x%8 or x+8>size for x in offsets):
        raise ValueError("invalid or overlapping record field")
def graph_issues(records):
    seen=set()
    issues=[]
    for r in records:
        rid=r["selfSC"]
        key=(r["parentSC"],r["callee46"])
        if r["valid"]!=1 or not 0<=r["parentSC"]<rid or key in seen:
            issues.append(f"record {rid} has invalid metadata or duplicate identity")
        seen.add(key)
        parent,callee=key
        bucket=((parent ^ callee ^ (callee>>18))+(callee>>36))&1023
        if r["buckets"]!=[bucket]:
            issues.append(f"record {rid} is not reachable exclusively from bucket {bucket}")
    return issues
