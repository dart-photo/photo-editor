#!/usr/bin/env python3
# Replaces float `scales` of every Resize whose output size is known with exact integer `sizes`
# (65 x 1.9846153 rounds down to 128 in ONNX Runtime >= 1.27 shape inference; the graph needs 129).
import sys, onnx, numpy as np
from onnx import numpy_helper, shape_inference
src, dst = sys.argv[1], sys.argv[2]
m = onnx.load(src)
vi = {v.name: v for v in list(m.graph.value_info) + list(m.graph.output)}
inits = {i.name: i for i in m.graph.initializer}
for n in m.graph.node:
    if n.op_type != "Resize" or len(n.input) < 3: continue
    sc = numpy_helper.to_array(inits[n.input[2]])
    if np.all(sc == np.round(sc)): continue
    dims = [d.dim_value for d in vi[n.output[0]].type.tensor_type.shape.dim]
    name = n.name + "_sizes"
    m.graph.initializer.append(numpy_helper.from_array(np.array(dims, dtype=np.int64), name))
    used = sum(i == n.input[2] for k in m.graph.node for i in k.input)
    if used == 1: m.graph.initializer.remove(inits[n.input[2]])
    n.input[2] = ""
    if len(n.input) == 3: n.input.append(name)
    else: n.input[3] = name
    print("fixed", n.name, sc.tolist(), "->", dims)
onnx.checker.check_model(m)
onnx.save(m, dst)
