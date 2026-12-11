const rl = require('readline').createInterface({ input: process.stdin });
process.stderr.write('fake server up\n');
rl.on('line', (l) => {
  const m = JSON.parse(l);
  if (m.id === undefined) return;
  let result;
  if (m.method === 'initialize') result = { protocolVersion: '2025-03-26', capabilities: { tools: {} }, serverInfo: { name: 'fake', version: '1' } };
  else if (m.method === 'tools/list') result = { tools: [{ name: 'echo', description: 'Echo', inputSchema: { type: 'object', properties: { text: { type: 'string' } } } }] };
  else if (m.method === 'tools/call') result = { content: [{ type: 'text', text: 'echo: ' + m.params.arguments.text }] };
  else if (m.method === 'crash') process.exit(5);
  else { process.stdout.write(JSON.stringify({ jsonrpc: '2.0', id: m.id, error: { code: -32601, message: 'nope' } }) + '\n'); return; }
  // Interleave a notification and a server->client request to make sure the bridge routes by id.
  process.stdout.write(JSON.stringify({ jsonrpc: '2.0', method: 'notifications/message', params: { level: 'info', data: 'hi' } }) + '\n');
  process.stdout.write(JSON.stringify({ jsonrpc: '2.0', id: 'srv-1', method: 'ping' }) + '\n');
  setTimeout(() => process.stdout.write(JSON.stringify({ jsonrpc: '2.0', id: m.id, result }) + '\n'), 30);
});
