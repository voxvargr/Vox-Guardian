// Vox Guardian - LM Studio client (streaming)
// Usage: node lmstream.js <model> <promptFile> <outFile> [maxTokens]
// Streams SSE chunks and writes incrementally so partial progress survives timeouts.
const fs = require('fs');
const http = require('http');

const modelId = process.argv[2];
const promptFile = process.argv[3];
const outFile = process.argv[4];
const maxTokens = parseInt(process.argv[5] || '4096', 10);

if (!modelId || !promptFile || !outFile) {
  console.error('Usage: node lmstream.js <model> <promptFile> <outFile> [maxTokens]');
  process.exit(4);
}

const body = JSON.stringify({
  model: modelId,
  messages: [{ role: 'user', content: fs.readFileSync(promptFile, 'utf8') }],
  max_tokens: maxTokens,
  temperature: 0.2,
  stream: true
});

const req = http.request({
  hostname: '127.0.0.1', port: 1234, path: '/v1/chat/completions', method: 'POST',
  headers: { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(body) },
  timeout: 300000
}, (res) => {
  if (res.statusCode !== 200) {
    let d = ''; res.on('data', c => d += c);
    res.on('end', () => { console.error('HTTP ' + res.statusCode + ': ' + d.slice(0, 300)); process.exit(1); });
    return;
  }
  let buf = '';
  let full = '';
  const out = fs.createWriteStream(outFile);
  res.on('data', (chunk) => {
    buf += chunk.toString();
    let idx;
    while ((idx = buf.indexOf('\n')) >= 0) {
      const line = buf.slice(0, idx).trim();
      buf = buf.slice(idx + 1);
      if (!line.startsWith('data:')) continue;
      const payload = line.slice(5).trim();
      if (payload === '[DONE]') continue;
      try {
        const j = JSON.parse(payload);
        const delta = j.choices && j.choices[0].delta && j.choices[0].delta.content;
        if (delta) { full += delta; out.write(delta); }
      } catch (e) { /* partial line */ }
    }
  });
  res.on('end', () => { out.end(); console.log('OK chars=' + full.length + ' -> ' + outFile); });
});
req.on('timeout', () => { console.error('TIMEOUT'); req.destroy(); process.exit(2); });
req.on('error', e => { console.error('ERROR: ' + e.message); process.exit(3); });
req.write(body);
req.end();
