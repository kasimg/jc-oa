#!/bin/sh
# 假 soffice (FilePreviewTest 夹具): 行为由同目录 mode 文件控制, 每次调用记一行到 journal.log。
# 调用契约 (common/file OfficePreviewSupport 照此实现):
#   <bin> --headless --convert-to pdf --outdir <dir> -env:UserInstallation=file://<profile> <src>
# 产物 = <outdir>/<src 去扩展名>.pdf; mode = ok|exit1|nooutput|sleep
# journal 写在最前且先不 fork 子进程: 1s 超时强杀前调用记录必已落盘
DIR=${0%/*}
[ "$DIR" = "$0" ] && DIR=.
echo "CALL :: $*" >> "$DIR/journal.log"
MODE=$(cat "$DIR/mode" 2>/dev/null || echo ok)
OUT=""
SRC=""
PREV=""
for a in "$@"; do
  if [ "$PREV" = "--outdir" ] || [ "$PREV" = "-outdir" ]; then OUT="$a"
  else
    case "$a" in
      -outdir|--outdir) ;;
      -*) ;;
      *) SRC="$a" ;;
    esac
  fi
  PREV="$a"
done
if [ "$MODE" = "exit1" ]; then exit 1; fi
if [ "$MODE" = "nooutput" ]; then exit 0; fi
if [ "$MODE" = "sleep" ]; then
  sleep 60
  printf 'done' > "$DIR/finished.marker"
  exit 0
fi
[ -n "$OUT" ] || OUT=$(dirname "$SRC")
NAME=$(basename "$SRC")
PDF='%PDF-1.4 FAKE-SOFFICE-CONVERTED'
mkdir -p "$OUT"
printf '%s' "$PDF" > "$OUT/${NAME%.*}.pdf"
exit 0
