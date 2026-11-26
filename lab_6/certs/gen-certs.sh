set -euo pipefail
ID="${1:?Укажите номер студенческого билета: ./gen-certs.sh 1234567}"

PROVIDED_P12=course-issuing-ca.p12     # выданное хранилище
PROVIDED_ALIAS=courseca
PROVIDED_PASS=nope

INT_PASS=nooope
SRV_PASS=nope_nope

INT_DAYS=50
SRV_DAYS=45

rm -f lab6-intermediate.* lab6-server.* provided-ca.crt

# 0. Публичный сертификат предоставленного CA
keytool -exportcert -rfc -alias $PROVIDED_ALIAS -storetype PKCS12 -keystore $PROVIDED_P12 \
  -storepass $PROVIDED_PASS -file provided-ca.crt

# 1. Промежуточный CA
keytool -genkeypair -alias lab6intermediate -keyalg RSA -keysize 2048 -validity $INT_DAYS \
  -storetype PKCS12 -keystore lab6-intermediate.p12 -storepass $INT_PASS -keypass $INT_PASS \
  -dname "CN=Lab6 Intermediate CA $ID, OU=Student $ID, O=Lab6Org, L=Moscow, ST=Moscow, C=RU"
keytool -certreq -alias lab6intermediate -keystore lab6-intermediate.p12 -storepass $INT_PASS \
  -file lab6-intermediate.csr
keytool -gencert -alias $PROVIDED_ALIAS -keystore $PROVIDED_P12 -storepass $PROVIDED_PASS \
  -infile lab6-intermediate.csr -outfile lab6-intermediate.crt -rfc -validity $INT_DAYS \
  -ext "bc:critical=ca:true,pathlen:0" -ext "KeyUsage=digitalSignature,keyCertSign"
keytool -importcert -alias rootCA -keystore lab6-intermediate.p12 -storepass $INT_PASS \
  -file $ROOT_CRT -noprompt
keytool -importcert -alias providedCA -keystore lab6-intermediate.p12 -storepass $INT_PASS \
  -file provided-ca.crt -noprompt
keytool -importcert -alias lab6intermediate -keystore lab6-intermediate.p12 -storepass $INT_PASS \
  -file lab6-intermediate.crt -noprompt

# 2. Серверный сертификат
keytool -genkeypair -alias server -keyalg RSA -keysize 2048 -validity $SRV_DAYS \
  -storetype PKCS12 -keystore lab6-server.p12 -storepass $SRV_PASS -keypass $SRV_PASS \
  -dname "CN=lab6-server-$ID, OU=Student $ID, O=Lab6Org, L=Moscow, ST=Moscow, C=RU"
keytool -certreq -alias server -keystore lab6-server.p12 -storepass $SRV_PASS -file lab6-server.csr
keytool -gencert -alias lab6intermediate -keystore lab6-intermediate.p12 -storepass $INT_PASS \
  -infile lab6-server.csr -outfile lab6-server.crt -rfc -validity $SRV_DAYS \
  -ext KeyUsage=digitalSignature,keyEncipherment -ext EKU=serverAuth -ext "bc:critical=ca:false" \
  -ext "san=dns:localhost,ip:127.0.0.1"

# 3. Цепочка в server.p12: root -> provided -> intermediate -> server
keytool -importcert -alias rootCA -keystore lab6-server.p12 -storepass $SRV_PASS -file $ROOT_CRT -noprompt
keytool -importcert -alias providedCA -keystore lab6-server.p12 -storepass $SRV_PASS -file provided-ca.crt -noprompt
keytool -importcert -alias lab6intermediate -keystore lab6-server.p12 -storepass $SRV_PASS -file lab6-intermediate.crt -noprompt
keytool -importcert -alias server -keystore lab6-server.p12 -storepass $SRV_PASS -file lab6-server.crt -noprompt

keytool -list -v -keystore lab6-server.p12 -storepass $SRV_PASS | grep -E "Alias|Entry type|chain length|Owner|Issuer|SHA256|Valid"
