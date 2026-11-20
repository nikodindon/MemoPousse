#!/usr/bin/env python3
"""Disposable Docker API + worker + synthetic provider. Never uses owner deployments.

Only this run's random names are removed. No public port or real model/key is used.
"""

import os
import secrets
import subprocess
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def main():
    suffix = secrets.token_hex(6)
    prefix = "memopousse-s02-test-" + suffix
    image = prefix + ":local"
    network, volume = prefix + "-net", prefix + "-data"
    names = []
    network_created = volume_created = image_created = False
    with tempfile.TemporaryDirectory(prefix="memopousse-container-ai-") as directory:
        root = Path(directory)
        values = {
            "MEMOPOUSSE_API_TOKEN": secrets.token_urlsafe(48),
            "MEMOPOUSSE_API_TOKEN_FILE": "",
            "MEMOPOUSSE_DATABASE_PATH": "/data/memopousse.sqlite3",
            "MEMOPOUSSE_STT_ENABLED": "true",
            "MEMOPOUSSE_STT_ENGINE": "litellm",
            "MEMOPOUSSE_STT_KIND": "self_hosted",
            "MEMOPOUSSE_STT_URL": "http://fake-stt:8081/v1",
            "MEMOPOUSSE_STT_MODEL": "synthetic-stt",
            "MEMOPOUSSE_STT_TIMEOUT": "15",
            "MEMOPOUSSE_AI_ENABLED": "true",
            "MEMOPOUSSE_CARDS_ENABLED": "true",
            "MEMOPOUSSE_AI_KIND": "self_hosted",
            "MEMOPOUSSE_AI_URL": "http://fake:8080/v1",
            "MEMOPOUSSE_AI_MODEL": "synthetic",
            "MEMOPOUSSE_AI_KEY": "",
            "MEMOPOUSSE_AI_KEY_FILE": "",
            "MEMOPOUSSE_AI_TIMEOUT": "10",
            "MEMOPOUSSE_AI_MAX_TOKENS": "2048",
            "MEMOPOUSSE_AI_MAX_ATTEMPTS": "2",
            "MEMOPOUSSE_AI_TEMPERATURE": "0",
            "MEMOPOUSSE_AI_DAILY_ATTEMPTS": "10",
            "MEMOPOUSSE_AI_QUEUE_LIMIT": "10",
            "MEMOPOUSSE_AI_JSON_MODE": "false",
            "MEMOPOUSSE_AI_PRIVATE_GATEWAY": "false",
            "MEMOPOUSSE_AI_TAILSCALE_HTTP_ADDRESS": "",
        }
        env_file = root / "test.env"
        env_file.write_text(
            "".join(f"{key}={value}\n" for key, value in values.items())
        )
        env_file.chmod(0o600)

        def command(args, allow_failure=False):
            result = subprocess.run(
                args,
                cwd=ROOT,
                capture_output=True,
                text=True,
                check=False,
                timeout=360,
                env={**os.environ, **values},
            )
            if result.returncode and not allow_failure:
                # No environment values, provider responses, prompts or container logs are echoed.
                raise RuntimeError("Isolated Docker test command failed: " + args[1])
            return None if result.returncode else result.stdout.strip()

        def run(name, extra, arguments):
            if (
                command(
                    [
                        "docker",
                        "inspect",
                        "--type",
                        "container",
                        "--format",
                        "{{.Id}}",
                        name,
                    ],
                    allow_failure=True,
                )
                is not None
            ):
                raise RuntimeError(
                    "Test container namespace already exists; refusing to replace it"
                )
            names.append(name)
            command(
                [
                    "docker",
                    "run",
                    "-d",
                    "--name",
                    name,
                    "--network",
                    network,
                    "--label",
                    "memopousse.test-sprint=02",
                    "--label",
                    "memopousse.test-run=" + suffix,
                    "--read-only",
                    "--cap-drop",
                    "ALL",
                    "--security-opt",
                    "no-new-privileges:true",
                    "--tmpfs",
                    "/tmp:size=16m,mode=1777",
                    "--pids-limit",
                    "64",
                    *extra,
                    image,
                    *arguments,
                ]
            )

        api = prefix + "-api"
        client = """
import json,os,urllib.request,uuid
base='http://127.0.0.1:8000'
def call(path,body=None,method=None):
    request=urllib.request.Request(base+path,
        data=json.dumps(body).encode() if body is not None else None,
        headers={'Authorization':'Bearer '+os.environ['MEMOPOUSSE_API_TOKEN'],'Content-Type':'application/json'},method=method)
    with urllib.request.urlopen(request,timeout=3) as response:
        return json.loads(response.read()) if response.status!=204 else None
"""
        try:
            command(
                [
                    "docker",
                    "compose",
                    "--env-file",
                    str(env_file),
                    "-p",
                    prefix,
                    "--profile",
                    "ai",
                    "config",
                    "--quiet",
                ]
            )
            command(["docker", "build", "-t", image, "backend"])
            image_created = True
            command(["docker", "network", "create", "--internal", network])
            network_created = True
            command(["docker", "volume", "create", volume])
            volume_created = True
            run(
                prefix + "-fake",
                [
                    "--network-alias",
                    "fake",
                    "--mount",
                    f"type=bind,source={ROOT / 'backend/tests/fake_llm.py'},target=/fixtures/fake_llm.py,readonly",
                ],
                [
                    "python",
                    "/fixtures/fake_llm.py",
                    "--host",
                    "0.0.0.0",
                    "--port",
                    "8080",
                    "--count-file",
                    "/tmp/calls",
                ],
            )
            run(
                api,
                [
                    "--env-file",
                    str(env_file),
                    "--mount",
                    f"type=volume,source={volume},target=/data",
                ],
                [],
            )
            for _ in range(60):
                ready = command(
                    [
                        "docker",
                        "exec",
                        api,
                        "python",
                        "-c",
                        client + "print(call('/ready')['status'])",
                    ],
                    allow_failure=True,
                )
                if ready == "ready":
                    break
                time.sleep(1)
            else:
                raise RuntimeError("Isolated API did not become ready")
            identifier = command(
                [
                    "docker",
                    "exec",
                    api,
                    "python",
                    "-c",
                    client
                    + """
config=call('/api/v1/ai/config')
assert not config['enabled']
call('/api/v1/ai/consent',{'provider_fingerprint':config['provider_fingerprint'],'enabled':True,'automatic_new':False},'PUT')
note=call('/api/v1/ingestions',{'id':str(uuid.uuid4()),'original_text':'MP02 Docker. Le Japon compte 47 préfectures.'})
path='/api/v1/ingestions/'+note['id']+'/analysis'
request={'provider_fingerprint':config['provider_fingerprint'],'consent':True,'source_revision':1}
assert call(path,request)['state']=='QUEUED'
assert call(path,request)['state']=='QUEUED'
print(note['id'])
""",
                ]
            )
            if len(identifier) != 36:
                raise RuntimeError("Invalid synthetic test identifier")
            run(
                prefix + "-worker",
                [
                    "--env-file",
                    str(env_file),
                    "--mount",
                    f"type=volume,source={volume},target=/data",
                ],
                ["python", "-m", "app.ai_worker", "--once"],
            )
            for _ in range(60):
                result = command(
                    [
                        "docker",
                        "exec",
                        api,
                        "python",
                        "-c",
                        client
                        + f"""
result=call('/api/v1/ingestions/{identifier}/analysis')
if result['state']=='SUCCEEDED':
    assert len(result['results'])==1
    item=result['results'][0]
    assert item['kind']=='knowledge' and item['verification']=='unverified'
    assert item['content']=='Le Japon compte 47 préfectures.'
    assert item['capture_id']=='{identifier}'
    print('PASS')
""",
                    ]
                )
                if result == "PASS":
                    break
                time.sleep(1)
            else:
                raise RuntimeError("Isolated worker did not publish a validated result")
            assert (
                command(["docker", "exec", prefix + "-fake", "cat", "/tmp/calls"])
                == "1"
            )
            assert command(["docker", "wait", prefix + "-worker"]) == "0"
            command(["docker", "exec", api, "python", "-m", "app.ai_health"])
            card_request = command(["docker", "exec", api, "python", "-c", client + f"""
result=call('/api/v1/ingestions/{identifier}/analysis')['results'][0]
review=call('/api/v1/ai/results/'+result['id']+'/review',{{'revision':result['revision'],'action':'verify'}},'POST')
config=call('/api/v1/ai/cards/config')
id=str(uuid.uuid4())
body={{'request_id':id,'result_revision':review['revision'],'source_revision':1,
      'provider_fingerprint':config['provider_fingerprint'],'consent':True}}
path='/api/v1/knowledge/'+result['id']+'/card-proposals'
assert call(path,body)['id']==id and call(path,body)['id']==id
print(id)
"""])
            run(prefix + "-cards", ["--env-file", str(env_file), "--mount",
                f"type=volume,source={volume},target=/data"], ["python", "-m", "app.ai_worker", "--once"])
            assert command(["docker", "wait", prefix + "-cards"]) == "0"
            command(["docker", "exec", api, "python", "-c", client + f"""
result=call('/api/v1/ai/card-requests/{card_request}')
assert result['state']=='SUCCEEDED' and len(result['proposals'])==1
assert result['prompt_version']=='memopousse-cards-1'
assert result['proposals'][0]['answer']=='47.'
"""])
            assert command(["docker", "exec", prefix + "-fake", "cat", "/tmp/calls"]) == "2"
            run(prefix + "-fake-stt", ["--network-alias", "fake-stt", "--mount",
                f"type=bind,source={ROOT / 'backend/tests/fake_stt.py'},target=/fixtures/fake_stt.py,readonly"],
                ["python", "/fixtures/fake_stt.py", "--host", "0.0.0.0", "--port", "8081"])
            audio_id = command(["docker", "exec", api, "python", "-c", client + """
import io,wave,math,hashlib
buffer=io.BytesIO()
with wave.open(buffer,'wb') as w:
    w.setparams((1,2,16000,0,'NONE','not compressed'))
    w.writeframes(b''.join(int(8000*math.sin(i*.2)).to_bytes(2,'little',signed=True) for i in range(4000)))
data=buffer.getvalue()
config=call('/api/v1/stt/config')
id=str(uuid.uuid4())
def upload():
    req=urllib.request.Request(base+'/api/v1/audio/'+id,data=data,method='POST',headers={
        'Authorization':'Bearer '+os.environ['MEMOPOUSSE_API_TOKEN'],'Content-Type':'audio/wav',
        'X-Audio-SHA256':hashlib.sha256(data).hexdigest(),'X-STT-Provider':config['provider_fingerprint'],
        'X-STT-Consent':'true','X-Audio-Language':'fr'})
    with urllib.request.urlopen(req,timeout=10) as r: return r.status
assert upload()==201 and upload()==200
print(id)
"""])
            run(prefix + "-stt", ["--env-file", str(env_file), "--mount",
                f"type=volume,source={volume},target=/data"],
                ["python", "-m", "app.stt_worker", "--once"])
            assert command(["docker", "wait", prefix + "-stt"]) == "0"
            command(["docker", "exec", api, "python", "-c", client + f"""
r=call('/api/v1/audio/{audio_id}')
assert r['state']=='READY' and r['text']=='MP03. Les poulpes ont trois cœurs.'
assert r['model']=='synthetic-stt' and r['attempts']==1
call('/api/v1/audio/{audio_id}',method='DELETE')
"""])
            passed = True
            message = "PASS: Docker API + separate worker + synthetic OpenAI provider; one AI call and one STT call, validated provenance, non-root/read-only/internal network."
        finally:
            cleanup_errors = []
            for name in reversed(names):
                exists = command(
                    [
                        "docker",
                        "inspect",
                        "--type",
                        "container",
                        "--format",
                        "{{.Id}}",
                        name,
                    ],
                    allow_failure=True,
                )
                if (
                    exists is not None
                    and command(["docker", "rm", "-f", name], allow_failure=True)
                    is None
                ):
                    cleanup_errors.append("container")
            if (
                volume_created
                and command(["docker", "volume", "rm", volume], allow_failure=True)
                is None
            ):
                cleanup_errors.append("volume")
            if (
                network_created
                and command(["docker", "network", "rm", network], allow_failure=True)
                is None
            ):
                cleanup_errors.append("network")
            if (
                image_created
                and command(["docker", "image", "rm", image], allow_failure=True)
                is None
            ):
                cleanup_errors.append("image")
            if cleanup_errors:
                raise RuntimeError(
                    "Isolated Docker cleanup incomplete: " + ", ".join(cleanup_errors)
                )
        if passed:
            print(message)


if __name__ == "__main__":
    main()
