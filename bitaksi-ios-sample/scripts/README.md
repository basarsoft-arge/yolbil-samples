# Changelog Generator

Bu dizin, proje için otomatik changelog oluşturma scriptini içerir.

## Script

### `changelog-generator.sh`
Gelişmiş changelog generator. Git commit'lerini versiyon tag'lerine göre gruplayarak ve kategorize ederek CHANGELOG.md oluşturur.

Commit messages are automatically categorized into:
- **Added** (feat): New features
- **Fixed** (fix): Bug fixes
- **Refactored** (refactor): Code refactoring
- **Documentation** (docs): Documentation changes
- **Style**: Code style changes
- **Tests**: Test-related changes
- **Merged**: Merge commits
- **Changed** (chore): Other changes

**Manuel Kullanım:**
```bash
./scripts/changelog-generator.sh
```

## Otomatik Çalıştırma

Changelog generator, **pre-commit hook** ile otomatik olarak çalışır. Her commit öncesi CHANGELOG.md dosyası otomatik olarak güncellenir ve commit'e dahil edilir.

### Pre-commit Hook

Hook dosyası `.git/hooks/pre-commit` konumunda bulunur ve her commit öncesi otomatik çalışır.

**Özellikler:**
- CHANGELOG.md staged değilse otomatik günceller
- Script hatası olsa bile commit devam eder (güvenlik için)
- Conflict durumunda commit'i durdurmaz

**Hook'u devre dışı bırakmak için:**
```bash
# Geçici olarak (tek commit için)
git commit --no-verify

# Kalıcı olarak
rm .git/hooks/pre-commit
```

Tag'ler oluşturulduktan sonra, changelog otomatik olarak versiyonlara göre gruplanır.

## Versiyon Tag'leri ile Kullanım

Changelog'un düzgün çalışması için versiyon tag'leri oluşturmanız önerilir:

```bash
# Yeni versiyon tag'i oluştur
git tag -a v1.0.0 -m "Version 1.0.0"

# Tag'i push et
git push origin v1.0.0
```

## Commit Message Format

The script automatically detects commit types using multiple methods:

### 1. Conventional Commits Prefix (Recommended)
```
feat: Add new feature
fix: Resolve bug
refactor: Restructure code
docs: Update documentation
style: Format code
test: Add tests
chore: Other changes
```

### 2. Keyword-Based Detection
The script also detects keywords at the start of commit messages:

**Added (feat):**
- `Add`, `Implement`, `Create`, `Introduce`, `New`, `Feature`

**Fixed (fix):**
- `Fix`, `Resolve`, `Correct`, `Repair`, `Solve`, `Bug`, `Issue`, `Error`, `Crash`

**Refactored:**
- `Refactor`, `Restructure`, `Reorganize`, `Cleanup`, `Clean`

**Updated/Improved:**
- `Update`, `Improve`, `Enhance`, `Optimize`, `Performance`
- If message contains "fix", "bug", "issue", or "error", it's categorized as Fixed

**Removed:**
- `Remove`, `Delete`, `Drop`, `Deprecate`

**Examples:**
```
Add navigation simulation support          → Added
Implement favorites view for CarPlay       → Added
Fix crash in map rendering                 → Fixed
Resolve synchronization issue              → Fixed
Refactor CarPlaySettingsViewController    → Refactored
Update documentation                      → Documentation
```

## Conflict Yönetimi

### Pre-commit Hook ile Conflict Önleme

Pre-commit hook, CHANGELOG.md'yi otomatik günceller ama conflict'i önlemek için:
- CHANGELOG.md dosyası her zaman otomatik oluşturulur
- Her developer kendi branch'inde güncel changelog'a sahip olur
- Merge sırasında conflict çıkarsa, otomatik çözüm script'i kullanılabilir

### Merge Sırasında Conflict Çözümü

Merge sırasında CHANGELOG.md için conflict çıkarsa:

```bash
# Otomatik çözüm script'ini çalıştır
./scripts/merge-changelog.sh

# Veya manuel olarak:
# 1. Conflict'i çözmek için changelog generator'ı tekrar çalıştırın:
./scripts/changelog-generator.sh

# 2. Çözülen dosyayı stage'e ekleyin:
git add CHANGELOG.md

# 3. Merge'e devam edin:
git commit
```

**Not:** `merge-changelog.sh` script'i conflict marker'larını temizleyip changelog'u yeniden oluşturur.

### GitLab Merge Request

GitLab CI/CD pipeline'ı merge request'lerde otomatik olarak changelog'u günceller. Ancak bu güncelleme otomatik commit edilmez, manuel commit gerekir.

## Notlar

- Script macOS'ta test edilmiştir ve bash 3.x ile çalışır (associative arrays kullanmaz)
- Git tag'leri Semantic Versioning formatında olmalıdır (örn: v1.0.0)
- CHANGELOG.md dosyası proje root dizininde oluşturulur
- Pre-commit hook, script hatası olsa bile commit'in devam etmesine izin verir (güvenlik için)
- Feature branch'lerde çalışırken, her branch kendi changelog'una sahip olur
- Merge sırasında conflict çıkarsa, `merge-changelog.sh` script'i ile otomatik çözülebilir

