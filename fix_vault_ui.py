import re

with open('app/src/main/java/com/pratham/cloudstorage/RemoteVaultScreen.kt', 'r') as f:
    content = f.read()

# Fix 1: Remove lifecycle compose import
content = content.replace('import androidx.lifecycle.compose.collectAsStateWithLifecycle\n', '')

# Fix 2: Replace collectAsStateWithLifecycle
content = content.replace('.collectAsStateWithLifecycle(emptyMap())', '.collectAsState(initial = emptyMap())')

# Fix 3: Fix Transfer model properties
bad_transfer_code = """                if (activeTransfers.isNotEmpty()) {
                    activeTransfers.values.forEach { transfer ->
                        if (transfer.status == TransferStatus.IN_PROGRESS) {
                            FlyingFileAnimation(isUpload = transfer.direction == TransferDirection.UPLOAD)
                        }
                    }
                }"""
                
good_transfer_code = """                if (activeTransfers.isNotEmpty()) {
                    activeTransfers.values.forEach { transfer ->
                        FlyingFileAnimation(isUpload = !transfer.isDownload)
                    }
                }"""

content = content.replace(bad_transfer_code, good_transfer_code)

with open('app/src/main/java/com/pratham/cloudstorage/RemoteVaultScreen.kt', 'w') as f:
    f.write(content)

print("Fixed syntax errors in RemoteVaultScreen.kt")
