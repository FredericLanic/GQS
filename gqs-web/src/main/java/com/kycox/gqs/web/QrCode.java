/*
  Copyright (C) 2026  Frédéric Lanic

  This program is free software: you can redistribute it and/or modify
  it under the terms of the GNU Affero General Public License as published
  by the Free Software Foundation, either version 3 of the License, or
  any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
  GNU Affero General Public License for more details.

  You should have received a copy of the GNU Affero General Public License
  along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.kycox.gqs.web;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.util.Map;

/**
 * Un QR code dessiné en SVG dans la page : la règle du navigateur des pages n'admet ni image ni script.
 *
 * @param size le côté, en modules, marge comprise
 * @param path le tracé des modules noirs
 */
record QrCode(int size, String path) {

  /** La marge blanche que demande la norme. */
  private static final int QUIET_ZONE = 4;

  static QrCode of(String content) {
    try {
      // Une taille nulle donne la plus petite : un point par module.
      BitMatrix modules = new QRCodeWriter()
          .encode(content, BarcodeFormat.QR_CODE, 0, 0, Map.of(EncodeHintType.MARGIN, QUIET_ZONE));
      StringBuilder path = new StringBuilder();
      for (int y = 0; y < modules.getHeight(); y++) {
        for (int x = 0; x < modules.getWidth(); x++) {
          if (modules.get(x, y)) {
            path.append('M').append(x).append(' ').append(y).append("h1v1h-1z");
          }
        }
      }
      return new QrCode(modules.getWidth(), path.toString());
    } catch (WriterException tooLong) {
      // Le contenu n'est pas cité : il porte le secret.
      throw new IllegalStateException("Contenu trop long pour un QR code", tooLong);
    }
  }

  @Override
  public String toString() {
    return "QrCode[" + size + "]";
  }
}
