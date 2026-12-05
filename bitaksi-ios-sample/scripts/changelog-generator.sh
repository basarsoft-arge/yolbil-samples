#!/bin/bash

# Gelişmiş Changelog Generator Script for iOS YolbilConnected
# Bu script git commit'lerini versiyon tag'lerine göre gruplayarak ve kategorize ederek CHANGELOG.md oluşturur
# Commit mesajları şu kategorilere ayrılır:
# - feat: Yeni özellikler
# - fix: Hata düzeltmeleri
# - refactor: Kod refaktörleri
# - docs: Dokümantasyon
# - style: Formatlama değişiklikleri
# - test: Test değişiklikleri
# - chore: Diğer değişiklikler
# macOS bash 3.x uyumlu (associative arrays kullanmaz)

# set -e kaldırıldı - hook'ta hata olsa bile commit devam etsin

# Renkler
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m' # No Color

# Proje dizini
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
CHANGELOG_FILE="$PROJECT_ROOT/CHANGELOG.md"
TEMP_DIR=$(mktemp -d)
trap "rm -rf $TEMP_DIR" EXIT

cd "$PROJECT_ROOT"

# Sessiz mod kontrolü (hook'tan çağrıldığında sessiz çalışır)
if [ "$1" != "--quiet" ]; then
    echo -e "${GREEN}Generating changelog...${NC}"
fi

# Commit mesajını kategorize et
# Gelişmiş algılama: commit mesajlarının başındaki ve içindeki anahtar kelimelere göre kategorize eder
categorize_commit() {
    local commit_msg="$1"
    local commit_hash="$2"
    local msg_lower=$(echo "$commit_msg" | tr '[:upper:]' '[:lower:]')
    
    # Önce açık prefix kontrolü (feat:, fix:, etc.)
    if [[ "$commit_msg" =~ ^[Ff]eat:? ]]; then
        echo "feat|$commit_msg|$commit_hash"
    elif [[ "$commit_msg" =~ ^[Ff]ix:? ]]; then
        echo "fix|$commit_msg|$commit_hash"
    elif [[ "$commit_msg" =~ ^[Bb]ug:? ]] || [[ "$commit_msg" =~ ^[Bb]ugfix:? ]]; then
        echo "fix|$commit_msg|$commit_hash"
    elif [[ "$commit_msg" =~ ^[Rr]efactor:? ]]; then
        echo "refactor|$commit_msg|$commit_hash"
    elif [[ "$commit_msg" =~ ^[Dd]ocs:? ]] || [[ "$commit_msg" =~ ^[Dd]ocumentation:? ]]; then
        echo "docs|$commit_msg|$commit_hash"
    elif [[ "$commit_msg" =~ ^[Ss]tyle:? ]]; then
        echo "style|$commit_msg|$commit_hash"
    elif [[ "$commit_msg" =~ ^[Tt]est:? ]]; then
        echo "test|$commit_msg|$commit_hash"
    elif [[ "$commit_msg" =~ ^[Mm]erge ]]; then
        echo "merge|$commit_msg|$commit_hash"
    # Added (feat) - Yeni özellikler
    elif [[ "$msg_lower" =~ ^(add|added|adds|adding|implement|implemented|implements|implementing|create|created|creates|creating|introduce|introduced|introduces|introducing|new|feature|features|enable|enabled|enables|enabling|support|supports|supporting) ]]; then
        echo "feat|$commit_msg|$commit_hash"
    # Fixed (fix) - Hata düzeltmeleri
    elif [[ "$msg_lower" =~ ^(fix|fixed|fixes|fixing|resolve|resolved|resolves|resolving|correct|corrected|corrects|correcting|repair|repaired|repairs|repairing|solve|solved|solves|solving|bug|bugs|bugfix|bugfixes|issue|issues|error|errors|crash|crashes|crashed|patch|patched|patches|patching) ]]; then
        echo "fix|$commit_msg|$commit_hash"
    # Refactored - Kod refaktörleri
    elif [[ "$msg_lower" =~ ^(refactor|refactored|refactors|refactoring|restructure|restructured|restructures|restructuring|reorganize|reorganized|reorganizes|reorganizing|cleanup|cleanups|clean|cleaned|cleans|cleaning|simplify|simplified|simplifies|simplifying) ]]; then
        echo "refactor|$commit_msg|$commit_hash"
    # Updated/Improved - Güncellemeler ve iyileştirmeler
    elif [[ "$msg_lower" =~ ^(update|updated|updates|updating|improve|improved|improves|improving|enhance|enhanced|enhances|enhancing|optimize|optimized|optimizes|optimizing|performance|perf) ]]; then
        # Update/improve genelde feature olabilir, ama "fix/bug/issue/error" içeriyorsa fix olarak algıla
        if [[ "$msg_lower" =~ (fix|bug|issue|error|crash|resolve|correct|repair|solve) ]]; then
            echo "fix|$commit_msg|$commit_hash"
        else
            echo "feat|$commit_msg|$commit_hash"
        fi
    # Removed - Kaldırılan özellikler
    elif [[ "$msg_lower" =~ ^(remove|removed|removes|removing|delete|deleted|deletes|deleting|drop|dropped|drops|dropping|deprecate|deprecated|deprecates|deprecating) ]]; then
        echo "chore|$commit_msg|$commit_hash"
    # Tests - Test değişiklikleri
    elif [[ "$msg_lower" =~ ^(test|tests|tested|testing|spec|specs|unit|integration|coverage) ]]; then
        echo "test|$commit_msg|$commit_hash"
    # Documentation - Dokümantasyon
    elif [[ "$msg_lower" =~ ^(doc|docs|documentation|document|documented|documenting|readme|comment|comments|commented|commenting|changelog) ]]; then
        echo "docs|$commit_msg|$commit_hash"
    else
        echo "chore|$commit_msg|$commit_hash"
    fi
}

# Kategori başlığı İngilizce (profesyonel, emoji yok)
get_category_title() {
    case "$1" in
        feat) echo "### Added" ;;
        fix) echo "### Fixed" ;;
        refactor) echo "### Refactored" ;;
        docs) echo "### Documentation" ;;
        style) echo "### Style" ;;
        test) echo "### Tests" ;;
        merge) echo "### Merged" ;;
        *) echo "### Changed" ;;
    esac
}

# Kategorilere commit ekle (geçici dosyalar kullanarak)
add_to_category() {
    local category="$1"
    local commit_line="$2"
    local temp_file="$TEMP_DIR/category_${category}.txt"
    
    if [ ! -f "$temp_file" ]; then
        touch "$temp_file"
    fi
    echo "$commit_line" >> "$temp_file"
}

# Kategori dosyasını yazdır
write_category() {
    local category="$1"
    local temp_file="$TEMP_DIR/category_${category}.txt"
    
    if [ -f "$temp_file" ] && [ -s "$temp_file" ]; then
        get_category_title "$category" >> "$CHANGELOG_FILE"
        echo "" >> "$CHANGELOG_FILE"
        while IFS= read -r line; do
            # Commit hash'i parantez içine al
            formatted_line=$(echo "$line" | sed 's/ \([a-f0-9]\{7\}\)$/ (\1)/')
            echo "- $formatted_line" >> "$CHANGELOG_FILE"
        done < "$temp_file"
        echo "" >> "$CHANGELOG_FILE"
        return 0
    fi
    return 1
}

# Kategori dosyalarını temizle
clear_categories() {
    rm -f "$TEMP_DIR"/category_*.txt
}

# CHANGELOG.md başlığı (İngilizce)
cat > "$CHANGELOG_FILE" << 'EOF'
# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

EOF

# Git tag'lerini versiyon numarasına göre sırala (en yeni önce)
TAGS=$(git tag --sort=-version:refname 2>/dev/null || echo "")

if [ -z "$TAGS" ]; then
    if [ "$1" != "--quiet" ]; then
        echo -e "${YELLOW}Warning: No git tags found. All commits will be shown under 'Unreleased'.${NC}"
    fi
    
    # Tag yoksa, tüm commit'leri kategorize et ve Unreleased altına ekle
    clear_categories
    
    git log --pretty=format:"%s (%h)" --no-merges | while IFS= read -r line; do
        if [ -n "$line" ]; then
            commit_hash=$(echo "$line" | awk '{print $NF}' | tr -d '()')
            commit_msg=$(echo "$line" | sed "s/ ($commit_hash)//")
            category_info=$(categorize_commit "$commit_msg" "$commit_hash")
            category=$(echo "$category_info" | cut -d'|' -f1)
            formatted_msg=$(echo "$category_info" | cut -d'|' -f2- | sed 's/|/ /')
            
            add_to_category "$category" "$formatted_msg"
        fi
    done
    
    # Kategorileri yaz
    has_content=false
    for category in feat fix refactor docs style test merge chore; do
        if write_category "$category"; then
            has_content=true
        fi
    done
    
    if [ "$has_content" = false ]; then
        echo "### Changed" >> "$CHANGELOG_FILE"
        echo "" >> "$CHANGELOG_FILE"
        echo "- No changes yet" >> "$CHANGELOG_FILE"
    fi
else
    # Her tag için commit'leri topla ve kategorize et
    PREVIOUS_TAG=""
    FIRST_TAG=true
    
    for TAG in $TAGS; do
        if [ "$FIRST_TAG" = true ]; then
            FIRST_TAG=false
            PREVIOUS_TAG="$TAG"
            continue
        fi
        
        # Versiyon başlığı
        echo "" >> "$CHANGELOG_FILE"
        echo "## [$TAG]" >> "$CHANGELOG_FILE"
        
        # Tarih bilgisi (macOS uyumlu)
        TAG_DATE=$(git log -1 --format=%ai "$TAG" 2>/dev/null || echo "")
        if [ -n "$TAG_DATE" ]; then
            if [[ "$OSTYPE" == "darwin"* ]]; then
                FORMATTED_DATE=$(date -j -f "%Y-%m-%d %H:%M:%S %z" "$TAG_DATE" "+%Y-%m-%d" 2>/dev/null || echo "$TAG_DATE" | cut -d' ' -f1)
            else
                FORMATTED_DATE=$(date -d "$TAG_DATE" "+%Y-%m-%d" 2>/dev/null || echo "$TAG_DATE" | cut -d' ' -f1)
            fi
            echo "" >> "$CHANGELOG_FILE"
            echo "### $FORMATTED_DATE" >> "$CHANGELOG_FILE"
            echo "" >> "$CHANGELOG_FILE"
        fi
        
        # Bu tag ile önceki tag arasındaki commit'leri kategorize et
        clear_categories
        
        if [ -n "$PREVIOUS_TAG" ]; then
            COMMITS=$(git log --pretty=format:"%s (%h)" --no-merges "$TAG..$PREVIOUS_TAG" 2>/dev/null || echo "")
        else
            COMMITS=$(git log --pretty=format:"%s (%h)" --no-merges "$TAG..HEAD" 2>/dev/null || echo "")
        fi
        
        if [ -n "$COMMITS" ]; then
            echo "$COMMITS" | while IFS= read -r line; do
                if [ -n "$line" ]; then
                    commit_hash=$(echo "$line" | awk '{print $NF}' | tr -d '()')
                    commit_msg=$(echo "$line" | sed "s/ ($commit_hash)//")
                    category_info=$(categorize_commit "$commit_msg" "$commit_hash")
                    category=$(echo "$category_info" | cut -d'|' -f1)
                    formatted_msg=$(echo "$category_info" | cut -d'|' -f2- | sed 's/|/ /')
                    
                    add_to_category "$category" "$formatted_msg"
                fi
            done
            
            # Kategorileri yaz
            has_content=false
            for category in feat fix refactor docs style test merge chore; do
                if write_category "$category"; then
                    has_content=true
                fi
            done
            
            if [ "$has_content" = false ]; then
                echo "### Changed" >> "$CHANGELOG_FILE"
                echo "" >> "$CHANGELOG_FILE"
                echo "- No changes" >> "$CHANGELOG_FILE"
            fi
        else
            echo "### Changed" >> "$CHANGELOG_FILE"
            echo "" >> "$CHANGELOG_FILE"
            echo "- No changes" >> "$CHANGELOG_FILE"
        fi
        
        PREVIOUS_TAG="$TAG"
    done
    
    # En eski tag'den önceki commit'ler (eğer varsa)
    if [ -n "$PREVIOUS_TAG" ]; then
        OLD_COMMITS=$(git log --pretty=format:"%s (%h)" --no-merges "$PREVIOUS_TAG..HEAD" 2>/dev/null || echo "")
        if [ -n "$OLD_COMMITS" ]; then
            echo "" >> "$CHANGELOG_FILE"
            echo "## [Unreleased]" >> "$CHANGELOG_FILE"
            echo "" >> "$CHANGELOG_FILE"
            
            clear_categories
            
            echo "$OLD_COMMITS" | while IFS= read -r line; do
                if [ -n "$line" ]; then
                    commit_hash=$(echo "$line" | awk '{print $NF}' | tr -d '()')
                    commit_msg=$(echo "$line" | sed "s/ ($commit_hash)//")
                    category_info=$(categorize_commit "$commit_msg" "$commit_hash")
                    category=$(echo "$category_info" | cut -d'|' -f1)
                    formatted_msg=$(echo "$category_info" | cut -d'|' -f2- | sed 's/|/ /')
                    
                    add_to_category "$category" "$formatted_msg"
                fi
            done
            
            # Kategorileri yaz
            for category in feat fix refactor docs style test merge chore; do
                write_category "$category"
            done
        fi
    fi
fi

echo "" >> "$CHANGELOG_FILE"
echo "---" >> "$CHANGELOG_FILE"
echo "" >> "$CHANGELOG_FILE"
echo "*This changelog is automatically generated. Last updated: $(date '+%Y-%m-%d %H:%M:%S')*" >> "$CHANGELOG_FILE"

if [ "$1" != "--quiet" ]; then
    echo -e "${GREEN}✓ CHANGELOG.md successfully generated!${NC}"
    echo -e "${GREEN}File location: $CHANGELOG_FILE${NC}"
fi
