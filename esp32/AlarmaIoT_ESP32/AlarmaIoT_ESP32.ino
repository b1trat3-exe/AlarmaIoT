#include "BluetoothSerial.h"

BluetoothSerial SerialBT;

const int PIN_LDR    = 34;
const int PIN_LASER  = 25;
const int PIN_BUZZER = 26;
const int PIN_LED    = 27;

bool armada = false;
bool alarmaActiva = false;
int umbral = 1500;
int cortesSeguidos = 0;
unsigned long ultimoEstado = 0;
unsigned long ultimoDebug = 0;

void enviar(const String &msg) {
  Serial.println(msg);
  if (SerialBT.hasClient()) {
    SerialBT.println(msg);
  }
}

int leerLuz() {
  long suma = 0;
  for (int i = 0; i < 10; i++) {
    suma += analogRead(PIN_LDR);
    delay(2);
  }
  return suma / 10;
}

void calibrar() {
  digitalWrite(PIN_LASER, HIGH);
  delay(400);
  int base = leerLuz();
  umbral = base / 2;
  enviar("CAL:" + String(base) + ":" + String(umbral));
}

void enviarEstado() {
  enviar("ST:" + String(armada ? 1 : 0) + ":" + String(alarmaActiva ? 1 : 0) +
         ":" + String(leerLuz()) + ":" + String(umbral));
}

void procesarComando(const String &cmd) {
  if (cmd == "ARM") {
    calibrar();
    armada = true;
    alarmaActiva = false;
    cortesSeguidos = 0;
    enviar("ACK:ARM");
  } else if (cmd == "DISARM") {
    armada = false;
    alarmaActiva = false;
    enviar("ACK:DISARM");
  } else if (cmd == "STATUS") {
    enviarEstado();
  } else if (cmd == "CAL") {
    calibrar();
    enviar("ACK:CAL");
  } else if (cmd == "TEST") {
    alarmaActiva = true;
    enviar("ACK:TEST");
  } else if (cmd == "RESET") {
    alarmaActiva = false;
    cortesSeguidos = 0;
    enviar("ACK:RESET");
  } else {
    enviar("ERR:CMD");
  }
}

void setup() {
  Serial.begin(115200);
  pinMode(PIN_LASER, OUTPUT);
  pinMode(PIN_BUZZER, OUTPUT);
  pinMode(PIN_LED, OUTPUT);
  pinMode(PIN_LDR, INPUT);

  digitalWrite(PIN_LASER, HIGH);
  digitalWrite(PIN_BUZZER, LOW);
  digitalWrite(PIN_LED, LOW);

  SerialBT.begin("AlarmaIoT");
  SerialBT.setTimeout(50);
  Serial.println("AlarmaIoT listo. Bluetooth: AlarmaIoT");
}

void loop() {
  if (SerialBT.available()) {
    String cmd = SerialBT.readStringUntil('\n');
    cmd.trim();
    cmd.toUpperCase();
    if (cmd.length() > 0) procesarComando(cmd);
  }

  if (Serial.available()) {
    String cmd = Serial.readStringUntil('\n');
    cmd.trim();
    cmd.toUpperCase();
    if (cmd.length() > 0) procesarComando(cmd);
  }

  if (armada && !alarmaActiva) {
    int luz = leerLuz();
    if (luz < umbral) cortesSeguidos++;
    else cortesSeguidos = 0;

    if (cortesSeguidos >= 3) {
      alarmaActiva = true;
      enviar("EVT:LASER_CORTADO:" + String(millis()));
    }
  }

  digitalWrite(PIN_BUZZER, alarmaActiva ? HIGH : LOW);
  digitalWrite(PIN_LED, armada ? HIGH : LOW);

  if (millis() - ultimoDebug > 500) {
    ultimoDebug = millis();
    Serial.printf("luz=%d umbral=%d armada=%d activa=%d\n", leerLuz(), umbral, armada, alarmaActiva);
  }

  if (millis() - ultimoEstado > 3000) {
    ultimoEstado = millis();
    if (SerialBT.hasClient()) enviarEstado();
  }
}
