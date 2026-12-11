import json, http.server, time
LOG = open(__import__('os').path.join(__import__('tempfile').gettempdir(), 'mx-fake-req.log'), 'a')
def sse(h, chunks):
    h.send_response(200); h.send_header('Content-Type', 'text/event-stream'); h.end_headers()
    for c in chunks:
        h.wfile.write(b'data: ' + json.dumps({"choices": [{"index": 0, "delta": c}]}).encode() + b'\n\n'); h.wfile.flush(); time.sleep(0.02)
    h.wfile.write(b'data: [DONE]\n\n')
class H(http.server.BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers['Content-Length'])))
        LOG.write(json.dumps(body) + '\n'); LOG.flush()
        model = body['model']; msgs = body['messages']; tools = body.get('tools')
        tool_msgs = [m for m in msgs if m['role'] == 'tool']
        if model in ('native', 'gemini'):
            if not tool_msgs:
                assert tools and any(t['function']['name'] == 'memory__create_entities' for t in tools), 'tools missing'
                first = {"index": 0, "id": "call_A", "type": "function", "function": {"name": "memory__create_entities", "arguments": ""}}
                if model == 'gemini': first["extra_content"] = {"google": {"thought_signature": "SIG123"}}
                sse(self, [{"role": "assistant", "content": "Let me save that."}, {"tool_calls": [first]},
                           {"tool_calls": [{"index": 0, "function": {"arguments": "{\"entities\":[{\"name\":\"Magin\","}}]},
                           {"tool_calls": [{"index": 0, "function": {"arguments": "\"entityType\":\"person\",\"observations\":[\"loves Solo Leveling\"]}]}"}}]},
                           {"tool_calls": [{"index": 1, "id": "call_B", "type": "function", "function": {"name": "thinking__sequentialthinking", "arguments": "{\"thought\":\"check\",\"thoughtNumber\":1,\"totalThoughts\":1,\"nextThoughtNeeded\":false}"}}]}])
            else:
                a = [m for m in msgs if m['role'] == 'assistant' and m.get('tool_calls')][-1]
                ids = [c['id'] for c in a['tool_calls']]
                ok = ids == ['call_A', 'call_B'] and [m['tool_call_id'] for m in tool_msgs] == ids
                sig = a['tool_calls'][0].get('extra_content', {}).get('google', {}).get('thought_signature')
                sse(self, [{"content": "Saved! ids_ok=%s sig=%s " % (ok, sig)}, {"content": "result=" + tool_msgs[0]['content'][:40].replace('\n', ' ')}])
        elif model == 'notools':
            if tools:
                self.send_response(400); self.send_header('Content-Type', 'application/json'); self.end_headers(); self.wfile.write(b'{"error":"tools not supported"}'); return
            sysm = msgs[0]['content']
            if not any('<tool_result' in (m['content'] if isinstance(m['content'], str) else '') for m in msgs[1:]):
                assert 'HOW TO CALL A TOOL' in sysm, 'no fallback prompt'
                sse(self, [{"content": "<tool_call>{\"name\": \"memory__search_"}, {"content": "nodes\", \"arguments\": {\"query\": \"magin\"}}</tool_call>"}])
            else:
                last = msgs[-1]['content']
                sse(self, [{"content": "From memory: " + ("FOUND" if 'Solo Leveling' in last else 'nothing') + " role=" + msgs[-1]['role']}])
        elif model == 'json':
            self.send_response(200); self.send_header('Content-Type', 'application/json'); self.end_headers()
            if not tool_msgs:
                msg = {"role": "assistant", "content": None, "tool_calls": [{"id": "j1", "type": "function", "function": {"name": "fs__write_file", "arguments": json.dumps({"path": "notes/a.md", "content": "# hi"})}}]}
            else:
                msg = {"role": "assistant", "content": "Wrote it: " + tool_msgs[0]['content'][:60]}
            self.wfile.write(json.dumps({"choices": [{"message": msg}]}).encode())
http.server.ThreadingHTTPServer(('127.0.0.1', 8130), H).serve_forever()
