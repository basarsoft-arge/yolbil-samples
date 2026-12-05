#!/bin/bash

# Merge sırasında changelog conflict'ini otomatik çözen script
# Bu script, merge işlemi sırasında CHANGELOG.md conflict'ini otomatik çözer
# Kullanım: git merge sırasında conflict çıktığında bu script'i çalıştırın

set -e

# Renkler
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'

PROJECT_ROOT="$(git rev-parse --show-toplevel)"
CHANGELOG_FILE="$PROJECT_ROOT/CHANGELOG.md"
SCRIPT_FILE="$PROJECT_ROOT/scripts/changelog-generator.sh"

cd "$PROJECT_ROOT"

echo -e "${YELLOW}Resolving changelog conflict...${NC}"

# CHANGELOG.md'de conflict var mı kontrol et
# git diff --check çıktısı "filename:line: leftover conflict marker" formatındadır
# Alternatif olarak dosyayı direkt kontrol edebiliriz
if git diff --check "$CHANGELOG_FILE" 2>/dev/null | grep -q "leftover conflict marker" || \
   [ -f "$CHANGELOG_FILE" ] && grep -q "^<<<<<<< " "$CHANGELOG_FILE" 2>/dev/null; then
    echo -e "${YELLOW}Conflict detected. Resolving automatically...${NC}"
    
    # Conflict marker'larını temizlemek için geçici olarak bir versiyonu al
    # (Generator zaten tüm commit'leri yeniden okuyacak, bu sadece marker'ları temizlemek için)
    git checkout --ours "$CHANGELOG_FILE" 2>/dev/null || true
    
    # Script'i çalıştırarak changelog'u yeniden oluştur
    # Bu, tüm commit geçmişini okuyarak conflict-free bir changelog oluşturur
    bash "$SCRIPT_FILE"
    
    # Çözülen dosyayı stage'e ekle
    git add "$CHANGELOG_FILE"
    
    echo -e "${GREEN}✓ Conflict resolved and changelog regenerated!${NC}"
    echo -e "${GREEN}You can continue with the merge.${NC}"
else
    echo -e "${GREEN}No conflict. Updating changelog...${NC}"
    bash "$SCRIPT_FILE"
    git add "$CHANGELOG_FILE" 2>/dev/null || true
fi

