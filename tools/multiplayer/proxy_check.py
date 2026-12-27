"""Move one real client through Velocity between two fresh loopback backends."""
from contextlib import contextmanager, ExitStack
import queue
import socket
import subprocess
import tempfile
import threading
from pathlib import Path
import tomllib
import zipfile

from bridge_check import CACHE, LAB, ROOT, prepare
from bridge_matrix import CLIENT, PROVIDERS, base_game, sha256


@contextmanager
def service(directory, jar, *, proxy=False):
    ready = queue.Queue()
    identifier = "Velocity" if proxy else directory.name

    def relay(process):
        with (directory / "server-console.log").open("w", encoding="utf-8") as log:
            for line in process.stdout:
                log.write(line)
                log.flush()
                print(identifier, line.rstrip(), flush=True)
                if "Done (" in line:
                    ready.put(True)
            ready.put(False)

    command = ["java", "-Xms192m", "-Xmx640m" if proxy else "-Xmx1400m", "-XX:ActiveProcessorCount=3",
               "-Dfile.encoding=UTF-8", "-Dvoxitect.traceDispatch=true", "-jar", str(jar)]
    if not proxy:
        command.append("nogui")
    with subprocess.Popen(command, cwd=directory, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace") as process:
        reader = threading.Thread(target=relay, args=(process,))
        reader.start()
        try:
            if not ready.get(timeout=420):
                raise RuntimeError("Service unavailable: " + identifier)
            yield
        finally:
            if reader.is_alive() and process.poll() is None:
                process.stdin.write("shutdown\n" if proxy else "stop\n")
                process.stdin.flush()
            process.wait(timeout=420)
            reader.join()
        if process.returncode:
            raise RuntimeError(f"{identifier} exited {process.returncode}")


def verify_client(log):
    text = log.read_text(encoding="utf-8")
    if "TRANSFER PASS Paper -> Spigot" not in text:
        raise RuntimeError("Backend transfer incomplete")
    if "Error executing task on Client" in text or "Duplicate handler name:" in text:
        raise RuntimeError("Client task failed during server transfer, see " + str(log))


def run():
    with ExitStack() as ports:
        listeners = [ports.enter_context(socket.socket()) for _ in range(3)]
        for listener in listeners:
            listener.bind(("127.0.0.1", 0))
        first, second, entry = [listener.getsockname()[1] for listener in listeners]
    provider = PROVIDERS[CLIENT][0] + ".jar"
    paper, paper_jar = prepare("Paper", "WorldEdit", first, version=CLIENT, provider=provider)
    base_game(paper_jar, paper)
    spigot, spigot_jar = prepare("Spigot", "WorldEdit", second, version=CLIENT, provider=provider)
    velocity = CACHE / "velocity-4.4.1.jar"
    if sha256(velocity) != "b42e65870c967e066c4ec464fcebfa115658facb676e0cce6077116b094e0b78":
        raise ValueError("Expected Velocity 4.4.1 build 1")
    proxy = Path(tempfile.mkdtemp(prefix="velocity-", dir=LAB))
    print("Proxy fixture", proxy, flush=True)
    with zipfile.ZipFile(velocity) as archive:
        text = archive.read("default-velocity.toml").decode()
    text = text.replace("0.0.0.0:25565", f"127.0.0.1:{entry}").replace("online-mode = true", "online-mode = false")
    text = text.replace("force-key-authentication = true", "force-key-authentication = false")
    servers = f'[servers]\nfirst = "127.0.0.1:{first}"\nsecond = "127.0.0.1:{second}"\ntry = ["first"]\n\n'
    # Omitting this table makes Velocity restore its three example host routes.
    servers += '[forced-hosts]\n"localhost" = ["first"]\n\n'
    text = text[:text.index("[servers]")] + servers + text[text.index("[advanced]"):]
    settings = tomllib.loads(text)
    if settings["bind"] != f"127.0.0.1:{entry}" or settings["query"]["enabled"]:
        raise ValueError("Proxy fixture must only bind its designated loopback port")
    (proxy / "velocity.toml").write_text(text, encoding="utf-8")

    with service(paper, paper_jar), service(spigot, spigot_jar), service(proxy, velocity, proxy=True):
        command = [str(ROOT / "gradlew.bat"), ":fabric:checkOpenGL", "-Pstory=transfer",
                   f"-PserverPort={entry}", "-PnativeDir=native/build/platforms", "--console=plain", "--max-workers=2"]
        with subprocess.Popen(command, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                              text=True, encoding="utf-8", errors="replace") as client:
            with (proxy / "client-console.log").open("w", encoding="utf-8") as log:
                for line in client.stdout:
                    print(line.rstrip(), flush=True)
                    log.write(line)
                if client.wait():
                    raise RuntimeError("Transfer client exited with an error")
            verify_client(proxy / "client-console.log")
    for directory in (paper, spigot):
        server = (directory / "server-console.log").read_text(encoding="utf-8")
        if "VoxitectCheck joined the game" not in server or "Dispatch confirm on" in server:
            raise AssertionError("Expected a real player join without a confirmed edit")
    print("PROXY_CHECK PASS Velocity 4.4.1, Paper -> Spigot", flush=True)


if __name__ == "__main__":
    run()
