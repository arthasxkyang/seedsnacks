"""使用已安装的 NeoForge 1.21.1 专服离线构建，可选独立专服测试。"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import time
import tomllib
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parent
BUILD = ROOT / "build"
DIST = ROOT / "dist"
NEO = Path("libraries/net/neoforged/neoforge/21.1.264")
ARGS = NEO / "win_args.txt"
GAME = "libraries/net/minecraft/server/1.21.1-20240808.144430/server-1.21.1-20240808.144430-srg.jar"
LICENSE = ROOT / "LICENSE"


def compile_mod(server, stage, source):
    src = ROOT / "src" / source
    res = src / "resources"
    info = tomllib.loads((res / "META-INF/neoforge.mods.toml").read_text("utf8"))["mods"][0]
    lines = (server / ARGS).read_text("utf8").splitlines()
    paths = next(s.split("=", 1)[1] for s in lines if s.startswith("-DlegacyClassPath=")).split(";")
    paths.extend([str(NEO / f"neoforge-21.1.264-{part}.jar") for part in ("server", "universal")])
    paths.append(GAME)
    classes = stage / source
    classes.mkdir()
    subprocess.run(["javac", "--release", "21", "-encoding", "UTF-8", "-proc:none",
                    "-Xlint:all,-classfile", "-Werror", "-cp", os.pathsep.join(paths),
                    "-d", classes, *sorted((src / "java").rglob("*.java"))], cwd=server, check=True)
    jar = stage / "{modId}-{version}.jar".format(**info)
    with ZipFile(jar, "x") as archive:
        archive.writestr(ZipInfo("META-INF/MANIFEST.MF"), b"Manifest-Version: 1.0\r\nFMLModType: MOD\r\n\r\n")
        archive.writestr(ZipInfo("META-INF/LICENSE"), LICENSE.read_bytes(), compress_type=ZIP_DEFLATED)
        for folder in (classes, res):
            for path in sorted(folder.rglob("*")):
                if path.is_file():
                    name = path.relative_to(folder).as_posix()
                    archive.writestr(ZipInfo(name), path.read_bytes(), compress_type=ZIP_DEFLATED)
    return jar


def check_jar(jar):
    with ZipFile(jar) as archive:
        names = set(archive.namelist())
        if archive.testzip() is not None or "seedsnacks/SeedSnacks.class" not in names:
            raise ValueError("模组入口或 JAR 校验失败")
        if any("probe" in name.lower() for name in names):
            raise ValueError("测试代码不得进入正式 JAR")
        metadata = tomllib.loads(archive.read("META-INF/neoforge.mods.toml").decode("utf8"))
        if metadata["license"] != "AGPL-3.0-only" or archive.read("META-INF/LICENSE") != LICENSE.read_bytes():
            raise ValueError("模组许可声明或许可证全文与项目不符")
        data = {name: json.loads(archive.read(name)) for name in names if name.endswith((".json", ".mcmeta"))}
        recipes = {Path(n).stem: d for n, d in data.items() if n.startswith("data/seedsnacks/recipe/")}
        foods = {d["result"]["id"].split(":")[1] for d in recipes.values()}
        if len(recipes) != 21 or len(foods) != 13:
            raise ValueError("配方或食物数量不符")
        for key, recipe in recipes.items():
            unlock = data[f"data/seedsnacks/advancement/recipes/food/{key}.json"]
            if (unlock["rewards"]["recipes"] != ["seedsnacks:" + key]
                    or unlock.get("neoforge:conditions") != recipe.get("neoforge:conditions")):
                raise ValueError(f"解锁条件或奖励与配方不符：{key}")
            if len(recipe.get("ingredients", [])) > 4:
                raise ValueError(f"无法在背包中合成：{key}")
        for lang in ("zh_cn", "en_us"):
            if set(data[f"assets/seedsnacks/lang/{lang}.json"]) != {"item.seedsnacks." + k for k in foods}:
                raise ValueError(lang)
        for key in foods:
            model = data[f"assets/seedsnacks/models/item/{key}.json"]
            png = archive.read(f"assets/seedsnacks/textures/item/{key}.png")
            if (model["textures"]["layer0"] != "seedsnacks:item/" + key
                    or not png.startswith(b"\x89PNG\r\n\x1a\n") or png[16:24] != b"\0\0\0\x10" * 2):
                raise ValueError(key)


def smoke(server, stage, jar, java, pack):
    if "eula=true" not in (server / "eula.txt").read_text("utf8").splitlines():
        raise RuntimeError("测试需要已接受许可的本地专服副本")
    probe = compile_mod(server, stage, "test")
    instance = stage / "server"
    for name in (["libraries", "config", "defaultconfigs", "mods", "kubejs", "ldlib2", "tacz"]
                 if pack else ["libraries"]):
        if (server / name).is_dir():
            shutil.copytree(server / name, instance / name, ignore=shutil.ignore_patterns(
                "seedsnacks*.jar", "*.key", "*.pem", "tasks", "logs", "NCR-Encryption.json"))
    shutil.copyfile(server / "eula.txt", instance / "eula.txt")
    mods = instance / "mods"
    mods.mkdir(exist_ok=True)
    for file in (jar, probe):
        shutil.copyfile(file, mods / file.name)
    (instance / "server.properties").write_text(
        "server-ip=127.0.0.1\nserver-port=0\nonline-mode=true\nwhite-list=true\nenforce-whitelist=true\n"
        "enable-query=false\nenable-rcon=false\nenable-status=false\nmax-players=1\n"
        "view-distance=2\nsimulation-distance=3\nlevel-type=minecraft\\:flat\nlevel-name=snack_test\n"
        'generator-settings={"layers":[{"block":"minecraft:bedrock","height":1}],"biome":"minecraft:plains"}\n'
        "generate-structures=false\nlevel-seed=1234\n", "ascii")
    log = BUILD / (stage.name + ".log")
    print("专服测试", log, flush=True)
    cmd = [java, "-Xms512m", "-Xmx10G" if pack else "-Xmx2G", "-XX:ActiveProcessorCount=8",
           "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dterminal.jline=false", "-Dterminal.ansi=false",
           "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=1", "-Dhttp.proxyHost=127.0.0.1",
           "-Dhttp.proxyPort=1", "@" + ARGS.as_posix(), "nogui"]
    with log.open("xb") as out:
        proc = subprocess.Popen(cmd, cwd=instance, stdin=subprocess.PIPE, stdout=out, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + 360
            while proc.poll() is None and time.monotonic() < deadline:
                text = log.read_text("utf8", errors="replace")
                if "SEEDSNACKS_PROBE_FAILED" in text or ("SEEDSNACKS_PROBE_OK" in text and "Done (" in text):
                    break
                time.sleep(0.5)
        finally:
            try:
                proc.communicate(b"stop\n", timeout=150)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait()
                raise
    text = log.read_text("utf8", errors="replace")
    markers = ["127.0.0.1:", "Done (", "SEEDSNACKS_PROBE_OK", "All dimensions are saved"]
    if proc.returncode or not all(k in text for k in markers) or "SEEDSNACKS_PROBE_FAILED" in text:
        raise RuntimeError(f"隔离服验证未通过，详见 {log}")
    print(next(line for line in text.splitlines() if "SEEDSNACKS_PROBE_OK" in line))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("server", type=Path, help="本机 NeoForge 21.1.264 专服目录，仅作读取")
    checks = parser.add_mutually_exclusive_group()
    checks.add_argument("--test", action="store_true", help="在新建的最小专服验证")
    checks.add_argument("--pack", action="store_true", help="在新建的整合包副本验证")
    parser.add_argument("--java", default="java", help="测试专服使用的 Java 21 可执行文件")
    args = parser.parse_args()
    server = args.server.resolve(strict=True)
    BUILD.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=BUILD, prefix="snacks-") as tmp:
        stage = Path(tmp)
        jar = compile_mod(server, stage, "main")
        check_jar(jar)
        if args.test or args.pack:
            smoke(server, stage, jar, shutil.which(args.java) or args.java, args.pack)
        DIST.mkdir(exist_ok=True)
        target = DIST / jar.name
        shutil.copyfile(jar, target)
        digest = hashlib.sha256(target.read_bytes()).hexdigest()
        target.with_suffix(".jar.sha256").write_text(f"{digest}  {target.name}\n", "ascii")
        print(target, digest)


if __name__ == "__main__":
    main()
