// Vox Guardian - LM Studio client for prompt engineering workflow
// Usage: node lmstudio_client.js <model> <promptFile> <outFile> [maxTokens]
// Example: node lmstudio_client.js qwen3-coder-30b-a3b-instruct prompt.txt out.kt 4096
const fs = require('fs');
const http = require('http');

const modelId = process.argv[2];
const promptFile = process.argv[3];
const outFile = process.argv[4];
const maxTokens = parseInt(process.argv[5] || '4096', 10);

if (!modelId || !promptFile || !outFile) {
  console.error('Usage: node lmstudio_client.js <model> <promptFile> <outFile> [maxTokens]');
  process.exit(4);
}

const body = JSON.stringify({
  model: modelId,
  messages: [{ role: 'user', content: fs.readFileSync(promptFile, 'utf8') }],
  max_tokens: maxTokens,
  temperature: 0.2,
  stream: false
});

const req = http.request({
  hostname: '127.0.0.1', port: 1234, path: '/v1/chat/completions', method: 'POST',
  headers: { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(body) },
  timeout: 600000
}, (res) => {
  let data = '';
  res.on('data', c => data += c);
  res.on('end', () => {
    if (res.statusCode !== 200) { console.error('HTTP ' + res.statusCode + ': ' + data.slice(0, 400)); process.exit(1); }
    const json = JSON.parse(data);
    const content = json.choices[0].message.content;
    fs.writeFileSync(outFile, content);
    console.log('OK model=' + json.model + ' completion_tokens=' + (json.usage ? json.usage.completion_tokens : '?') + ' -> ' + outFile);
  });
});
req.on('timeout', () => { console.error('TIMEOUT after 600s'); req.destroy(); process.exit(2); });
req.on('error', e => { console.error('ERROR: ' + e.message); process.exit(3); });
req.write(body);
req.end();
