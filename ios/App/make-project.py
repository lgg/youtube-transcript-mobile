#!/usr/bin/env python3
"""Generate a small deterministic Xcode project for the app and native share extension.
No external project generator or signing credentials required.
"""
import hashlib
import json
import os
import plistlib
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[2]
project = Path(sys.argv[1]).resolve()
project.mkdir(parents=True, exist_ok=True)
objects = {}

def ref(label):
    return hashlib.sha256(label.encode()).hexdigest()[:24].upper()

def q(value):
    return json.dumps(str(value), ensure_ascii=False)

def obj(label, isa, **fields):
    key = ref(label)
    assert key not in objects, label
    objects[key] = {"isa": isa, **fields}
    return key

def refs(items):
    return "(" + ",".join(items) + ",)" if items else "()"

def mapping(values):
    return "{" + "".join(k + " = " + v + ";" for k, v in values.items()) + "}"

def source(path, filetype):
    path = Path(path)
    return obj("file:" + str(path.relative_to(root)), "PBXFileReference",
               lastKnownFileType=filetype, path=q(path), sourceTree=q("<absolute>"))

def buildfile(target, kind, file_ref, **fields):
    return obj(f"{target}:{kind}:{file_ref}", "PBXBuildFile", fileRef=file_ref, **fields)

def phase(target, isa, files, **fields):
    return obj(f"{target}:{isa}", isa, buildActionMask="2147483647",
               files=refs(files), runOnlyForDeploymentPostprocessing="0", **fields)

def config(label, values):
    ids = []
    for name in ("Debug", "Release"):
        settings = dict(values)
        settings["SWIFT_OPTIMIZATION_LEVEL"] = "-Onone" if name == "Debug" else "-O"
        ids.append(obj(label + ":" + name, "XCBuildConfiguration",
                       buildSettings=mapping({k: q(v) for k,v in settings.items()}), name=name))
    return obj(label + ":configs", "XCConfigurationList", buildConfigurations=refs(ids),
               defaultConfigurationIsVisible="0", defaultConfigurationName="Release")

info = plistlib.loads((root / "ios/App/Info.plist").read_bytes())
common = dict(SDKROOT="iphoneos", IPHONEOS_DEPLOYMENT_TARGET="16.0", SWIFT_VERSION="5.0",
              TARGETED_DEVICE_FAMILY="1,2", ARCHS="arm64", ONLY_ACTIVE_ARCH="NO",
              CODE_SIGNING_ALLOWED="NO", CODE_SIGNING_REQUIRED="NO", GENERATE_INFOPLIST_FILE="NO",
              MARKETING_VERSION=info["CFBundleShortVersionString"], CURRENT_PROJECT_VERSION=info["CFBundleVersion"],
              CLANG_ENABLE_MODULES="YES")
core = [source(p, "sourcecode.swift") for p in sorted((root / "ios/Core").glob("*.swift"))]
# Top-level app sources only: MakeIcons is a standalone build script and Share is its own target.
app_sources = core + [source(p, "sourcecode.swift") for p in sorted((root / "ios/App").glob("*.swift"))
                      if p.name != "MakeIcons.swift"]
ext_sources = core + [source(root / "ios/App/Share/ShareViewController.swift", "sourcecode.swift")]
app_resources = [source(root / "ios/App/ru.lproj", "folder"),
                 source(root / "ios/App/ThirdPartyNotices.txt", "text"),
                 source(root / "ios/App/Privacy", "folder")]
ext_resources = [source(root / "ios/App/Share/ru.lproj", "folder")]
app_product = obj("app-product", "PBXFileReference", explicitFileType="wrapper.application",
                  path="YouTubeTranscript.app", sourceTree="BUILT_PRODUCTS_DIR")
ext_product = obj("ext-product", "PBXFileReference", explicitFileType="wrapper.app-extension",
                  path="TranscriptShare.appex", sourceTree="BUILT_PRODUCTS_DIR")
products = obj("products", "PBXGroup", children=refs([app_product,ext_product]), name="Products", sourceTree=q("<group>"))
main_group = obj("group", "PBXGroup", children=refs(list(dict.fromkeys(app_sources+ext_sources+app_resources+ext_resources+[products]))), sourceTree=q("<group>"))

def target(label, name, product, sources, resources, plist, bundle, extension=False, dependencies=(), extra_phases=()):
    flags = dict(common, PRODUCT_NAME=name, PRODUCT_BUNDLE_IDENTIFIER=bundle, INFOPLIST_FILE=str(root/plist),
                 SKIP_INSTALL="YES" if extension else "NO")
    if os.environ.get("YT_TRANSCRIPT_ENABLE_APP_GROUP") == "1":
        flags["CODE_SIGN_ENTITLEMENTS"] = str(root / "ios/App/HistorySharing.entitlements")
    if extension:
        flags["APPLICATION_EXTENSION_API_ONLY"] = "YES"
    phases = [
        phase(label, "PBXSourcesBuildPhase", [buildfile(label,"source",f) for f in sources]),
        phase(label, "PBXFrameworksBuildPhase", []),
        phase(label, "PBXResourcesBuildPhase", [buildfile(label,"resource",f) for f in resources]),
        *extra_phases,
    ]
    return obj(label, "PBXNativeTarget", buildConfigurationList=config(label,flags), buildPhases=refs(phases),
               buildRules="()", dependencies=refs(dependencies), name=name, productName=name,
               productReference=product, productType=q("com.apple.product-type.app-extension" if extension else "com.apple.product-type.application"))

extension = target("ext", "TranscriptShare", ext_product, ext_sources, ext_resources,
                   "ios/App/Share/Info.plist", info["CFBundleIdentifier"]+".share", True)
proxy = obj("extension-proxy", "PBXContainerItemProxy", containerPortal=ref("project"), proxyType="1",
            remoteGlobalIDString=extension, remoteInfo="TranscriptShare")
dependency = obj("extension-dependency", "PBXTargetDependency", target=extension, targetProxy=proxy)
embed = phase("app","PBXCopyFilesBuildPhase",
              [buildfile("app","embed",ext_product,settings="{ATTRIBUTES=(RemoveHeadersOnCopy,);}")],
              dstPath=q(""), dstSubfolderSpec="13", name=q("Embed App Extensions"))
app = target("app", "YouTubeTranscript", app_product, app_sources, app_resources,
             "ios/App/Info.plist", info["CFBundleIdentifier"], dependencies=[dependency],extra_phases=[embed])
project_id = obj("project", "PBXProject", buildConfigurationList=config("project",common),
                 compatibilityVersion=q("Xcode 14.0"), developmentRegion="en", hasScannedForEncodings="0",
                 knownRegions="(en,ru,Base,)", mainGroup=main_group, productRefGroup=products,
                 projectDirPath=q(""), projectRoot=q(""), targets=refs([app,extension]),
                 attributes="{LastUpgradeCheck=1600;}")
text = "// !$*UTF8*$!\\n{archiveVersion=1;classes={};objectVersion=56;objects={\\n"
text += "".join(k+" = "+mapping(v)+";\\n" for k,v in objects.items())
text += "};rootObject="+project_id+";}\\n"
(project / "project.pbxproj").write_text(text.replace("\\n","\n"), encoding="utf-8")
