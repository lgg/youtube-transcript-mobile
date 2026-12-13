"use strict";
const $=id=>document.getElementById(id);
const repo="https://github.com/lgg/youtube-transcript-mobile";
const raw="https://raw.githubusercontent.com/lgg/youtube-transcript-mobile/master/altstore.json";
const site="https://lgg.github.io/youtube-transcript-mobile/";
const media=matchMedia("(prefers-color-scheme: dark)");
const ru=/^ru\b/i.test(navigator.language||"");
const dictionary={subtitle:"Субтитры YouTube — в текст",androidVersion:"Android 10+",manual:"Вручную",updates:"Установи один раз",obtainiumDesc:"Добавь приложение с уже настроенными фильтрами Android-релизов.",addObtainium:"Добавить в Obtainium",getObtainium:"Нет Obtainium? Установить",manualSetup:"Настройка вручную",addRepo:"Открой Obtainium → Add app → вставь адрес репозитория.",releaseFilter:"Укажи фильтр названий релизов (без pre-release).",apkFilter:"Укажи фильтр APK, добавь и установи приложение.",manualApk:"Установка APK",apkDesc:"Скачай последний стабильный Android-билд и открой на телефоне.",downloadApk:"Скачать APK",apkNote:"Разреши установку из этого источника, если Android попросит. Obtainium отслеживает новые релизы. При смене подписи потребуется переустановка; заранее сохраните важные данные.",iosDesc:"Добавь источник один раз — для установки и будущих обновлений.",addSource:"Открыть установщик · Добавить источник",sourceStep:"Открой Browse → Sources (или Repositories), нажми + и вставь эту ссылку.",getInstaller:"Установить менеджер",fallback:"Резервная ссылка",rawNote:"Если основной источник недоступен, используй raw JSON. Не копируй адрес страницы просмотра файла на GitHub.",signNote:"Нужна личная подпись и её периодическое продление. AltStore PAL не поддерживается.",featherNote:"Для Feather нужен совместимый сертификат подписи.",manualIpa:"Установка IPA",ipaDesc:"Скачай IPA и открой его в установщике для подписи и установки.",downloadIpa:"Скачать IPA",previewNote:"Preview: установка на реальном iPhone ещё не проверена.",releases:"Релизы",starGithub:"Поставить звезду",versionLabel:"Версия",requires:"Требования",confirmSource:"Подтверди добавление источника и установи YouTube Transcript Mobile из каталога.",deepHint:"Если установщик не открылся, используй инструкцию ниже.",legacyAltStore:"Ссылка для старых версий AltStore"};
if(ru){document.documentElement.lang="ru";document.querySelectorAll("[data-i18n]").forEach(el=>{el.textContent=dictionary[el.dataset.i18n]||el.textContent});}
const moon='<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20 15.1A8.4 8.4 0 0 1 8.9 4 8.4 8.4 0 1 0 20 15.1Z"/></svg>';
const sun='<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" aria-hidden="true"><circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M2 12h2m16 0h2M4.9 4.9l1.4 1.4m11.4 11.4 1.4 1.4M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></svg>';
let theme;try{theme=localStorage.getItem("yt-theme")}catch{}
function applyTheme(){if(theme==="dark"||theme==="light")document.documentElement.dataset.theme=theme;else delete document.documentElement.dataset.theme;const dark=theme==="dark"||(!theme&&media.matches);const b=$("theme");b.innerHTML=dark?sun:moon;const name=ru?(dark?"Светлая тема":"Тёмная тема"):(dark?"Light theme":"Dark theme");b.setAttribute("aria-label",name);b.title=name}
function saveTheme(){try{if(theme)localStorage.setItem("yt-theme",theme);else localStorage.removeItem("yt-theme")}catch{}applyTheme()}
$("theme").addEventListener("click",()=>{const dark=theme==="dark"||(!theme&&media.matches);theme=dark?"light":"dark";saveTheme()});media.addEventListener?.("change",applyTheme);applyTheme();
function select(group,button){if(!button)return;group.querySelectorAll('[role="tab"]').forEach(b=>{const on=b===button;b.setAttribute("aria-selected",String(on));b.tabIndex=on?0:-1;$(b.getAttribute("aria-controls")).hidden=!on})}
document.querySelectorAll('[role="tablist"]').forEach(group=>{group.addEventListener("click",e=>{const b=e.target.closest('[role="tab"]');if(b&&b.closest('[role="tablist"]')===group)select(group,b)});group.addEventListener("keydown",e=>{const buttons=[...group.querySelectorAll('[role="tab"]')];const i=buttons.indexOf(document.activeElement);if(i<0||!["ArrowLeft","ArrowRight","Home","End"].includes(e.key))return;e.preventDefault();const n=e.key==="Home"?0:e.key==="End"?buttons.length-1:(i+(e.key==="ArrowRight"?1:-1)+buttons.length)%buttons.length;select(group,buttons[n]);buttons[n].focus()});select(group,group.querySelector('[aria-selected="true"]'))});
const ua=navigator.userAgent||"", isIOS=/iPad|iPhone|iPod/i.test(ua)||(/Mac/i.test(navigator.platform||"")&&navigator.maxTouchPoints>1);
const hash=location.hash.toLowerCase();
const params=new URLSearchParams(location.search);
const installAction=params.get("install");
const downloadAction=params.get("download");
const forcedIOS=installAction==="altstore"||downloadAction==="ipa";
const forcedAndroid=installAction==="obtainium"||downloadAction==="apk";
select($("platform"),$((forcedIOS||(!forcedAndroid&&(hash==="#ios"||(hash!=="#android"&&isIOS))))?"ios-tab":"android-tab"));
if(installAction==="altstore")select($("altstore-tab").closest('[role="tablist"]'),$("altstore-tab"));
if(installAction==="obtainium")select($("obtainium-tab").closest('[role="tablist"]'),$("obtainium-tab"));
if(downloadAction==="apk")select($("apk-tab").closest('[role="tablist"]'),$("apk-tab"));
if(downloadAction==="ipa")select($("ipa-tab").closest('[role="tablist"]'),$("ipa-tab"));
let noticeTimer;
function notify(s){clearTimeout(noticeTimer);$("notice").textContent=s;noticeTimer=setTimeout(()=>{$("notice").textContent=""},3500)}
document.querySelectorAll("[data-copy]").forEach(b=>{const label=ru?"Копировать":"Copy";b.title=label;b.setAttribute("aria-label",label);b.addEventListener("click",async()=>{let ok=false;try{await navigator.clipboard.writeText(b.dataset.copy);ok=true}catch{const t=document.createElement("textarea");t.value=b.dataset.copy;t.style.position="fixed";t.style.opacity="0";document.body.append(t);t.select();try{ok=document.execCommand("copy")}catch{}t.remove()}if(ok){b.classList.add("copied");const original=b.innerHTML;b.innerHTML='<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><path d="m5 12 4 4 10-10"/></svg>';setTimeout(()=>{b.innerHTML=original;b.classList.remove("copied")},1100);notify(ru?"Скопировано":"Copied")}else{const s=getSelection();const range=document.createRange();range.selectNodeContents(b.nextElementSibling);s.removeAllRanges();s.addRange(range);notify(ru?"Выделено — скопируй вручную":"Selected — copy manually")}})});
async function getJSON(url){
  const controller=new AbortController();
  const timer=setTimeout(()=>controller.abort(),6000);
  try{const res=await fetch(url,{cache:"no-cache",signal:controller.signal});if(!res.ok)throw Error("HTTP "+res.status);return await res.json()}finally{clearTimeout(timer)}
}
function applyAndroid(v){
  if(typeof v?.version!=="string"||!/^\d+\.\d+\.\d+$/.test(v.version)||v.downloadURL!==repo+"/releases/download/android-v"+v.version+"/YouTubeTranscript-Android-"+v.version+".apk")return false;
  $("android-version").textContent=v.version;$("apk-link").href=v.downloadURL;return true;
}
function applyIOS(v){
  if(typeof v?.version!=="string"||!/^\d+\.\d+\.\d+$/.test(v.version)||typeof v.downloadURL!=="string"||!v.downloadURL.startsWith(repo+"/releases/download/ios-v")||!v.downloadURL.endsWith("/YouTubeTranscript-iOS-"+v.version+".ipa"))return false;
  $("ipa-link").href=v.downloadURL;$("ios-version").textContent=v.version;
  const channel=$("ios-channel");channel.textContent=v.marketingVersion?.replace(v.version,"").trim()||"";channel.hidden=!channel.textContent;
  if(typeof v.minOSVersion==="string")$("ios-requirement").textContent="iOS "+v.minOSVersion.replace(/\.0$/,"")+"+";
  return true;
}
function compareVersions(a,b){const x=a.split(".").map(Number),y=b.split(".").map(Number);for(let i=0;i<3;i++){if(x[i]!==y[i])return x[i]-y[i]}return 0}
async function loadVersions(){
  const [android,catalog,rawCatalog,releases]=await Promise.allSettled([
    getJSON("./android-release.json"),getJSON(site+"altstore.json"),getJSON(raw),getJSON("https://api.github.com/repos/lgg/youtube-transcript-mobile/releases?per_page=100")
  ]);
  if(android.status==="fulfilled")applyAndroid(android.value);
  const versions=[catalog,rawCatalog].filter(x=>x.status==="fulfilled").map(x=>x.value?.apps?.[0]?.versions?.[0]).filter(v=>typeof v?.version==="string");
  versions.sort((a,b)=>compareVersions(b.version,a.version));
  for(const v of versions){if(applyIOS(v))break}
  if(releases.status==="fulfilled"&&Array.isArray(releases.value)){
    const stable=releases.value.filter(r=>!r.draft&&!r.prerelease&&/^android-v\d+\.\d+\.\d+$/.test(r.tag_name)).map(r=>({version:r.tag_name.slice(9),downloadURL:r.assets?.find(a=>a.name==="YouTubeTranscript-Android-"+r.tag_name.slice(9)+".apk")?.browser_download_url})).filter(v=>v.downloadURL).sort((a,b)=>compareVersions(b.version,a.version));
    if(stable[0]&&compareVersions(stable[0].version,$("android-version").textContent)>=0)applyAndroid(stable[0]);
    const mobile=releases.value.filter(r=>!r.draft&&/^ios-v\d+\.\d+\.\d+(?:-|$)/.test(r.tag_name)).map(r=>{const version=r.tag_name.match(/^ios-v(\d+\.\d+\.\d+)/)[1];return {version,downloadURL:r.assets?.find(a=>a.name==="YouTubeTranscript-iOS-"+version+".ipa")?.browser_download_url,marketingVersion:r.prerelease?version+" Preview"+(r.tag_name.includes("-preview.")?" "+r.tag_name.split("-preview.")[1]:""):version}}).filter(v=>v.downloadURL).sort((a,b)=>compareVersions(b.version,a.version));
    if(mobile[0]&&compareVersions(mobile[0].version,$("ios-version").textContent)>0)applyIOS(mobile[0]);
  }
}
async function routeInstall(){
  // Only launch known, preconfigured native links on the matching platform.
  // Browsers may require a second user gesture; manual controls always remain visible.
  if((installAction==="altstore"&&isIOS)||(installAction==="obtainium"&&/Android/i.test(ua))){
    const link=installAction==="altstore"?document.querySelector("#altstore .primary"):$("obtainium-link");
    if(link){try{location.href=link.href}catch{}}
  }
  await loadVersions();
  if(downloadAction==="apk"||downloadAction==="ipa"){
    const link=$(downloadAction+"-link");
    if(link&&link.href.startsWith(repo+"/releases/download/"))location.assign(link.href);
  }
}


const compactHeader=$("compact-header");
const compactMedia=matchMedia("(max-width: 600px)");
const wordmark=compactHeader.querySelector(".wordmark");
function syncCompactHeader(){
  const show=compactMedia.matches&&document.querySelector(".hero").getBoundingClientRect().bottom<=compactHeader.getBoundingClientRect().bottom;
  compactHeader.classList.toggle("is-compact",show);
  wordmark.setAttribute("aria-hidden",String(!show));
  wordmark.tabIndex=show?0:-1;
}
let headerFrame=0;
function queueHeader(){if(headerFrame)return;headerFrame=requestAnimationFrame(()=>{headerFrame=0;syncCompactHeader()})}
addEventListener("scroll",queueHeader,{passive:true});addEventListener("resize",queueHeader);compactMedia.addEventListener?.("change",queueHeader);syncCompactHeader();
if(ru){document.querySelector(".github-star").setAttribute("aria-label","Поставить звезду на GitHub");const b=document.querySelector(".release-button");b.setAttribute("aria-label","Релизы");b.title="Релизы";$("star-count").title="Последнее известное число звёзд GitHub"}
async function refreshStars(){
  try{
    const response=await fetch("https://api.github.com/repos/lgg/youtube-transcript-mobile",{cache:"no-cache",headers:{Accept:"application/vnd.github+json"}});
    if(!response.ok)return;
    const value=(await response.json()).stargazers_count;
    if(!Number.isSafeInteger(value)||value<0)return;
    $("star-number").textContent=new Intl.NumberFormat(navigator.language).format(value);
    $("star-count").title=ru?"Звёзды на GitHub":"GitHub stars";
  }catch{}
}
refreshStars();

routeInstall();
